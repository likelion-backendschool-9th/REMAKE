<#
.SYNOPSIS
  Docker grafana/k6 이미지로 backend/perf/k6 스크립트를 실행하고 결과를 results/에 저장한다.

.EXAMPLE
  .\backend\perf\scripts\run-k6.ps1 -Script baseline
  .\backend\perf\scripts\run-k6.ps1 -Script load-peak -ExtraEnv @{ QUICK = "true" }
  .\backend\perf\scripts\run-k6.ps1 -Script baseline -Target prod
#>
param(
    [Parameter(Mandatory = $true)]
    [ValidateSet("baseline", "load-peak", "spike", "concurrency", "db-pool", "events-burst", "upload-oom", "ocr-scan-oom", "ai-recipe-isolation", "meal-plan-queue")]
    [string]$Script,

    [ValidateSet("local", "prod")]
    [string]$Target = "local",

    [string]$BaseUrl = "",

    [string]$Network = "remake-perf_default",

    [string]$K6Image = "grafana/k6:2.4.0",

    [hashtable]$ExtraEnv = @{}
)

$ErrorActionPreference = "Stop"

if ($Target -eq "prod" -and $Script -ne "baseline") {
    throw "안전 수칙 위반: 공용 운영 서버(prod)에서는 'baseline' 스모크 스크립트만 허용됩니다. 고부하/스파이크/동시성/업로드 테스트는 local(2GB Docker)에서만 실행하세요."
}

if ([string]::IsNullOrWhiteSpace($BaseUrl)) {
    $BaseUrl = if ($Target -eq "prod") { "https://remake.newlecture.com" } else { "http://perf-backend:8080" }
}

# -Target local 우회 방지: 로컬 대상 호스트가 아니면 차단
if ($Target -eq "local") {
    try {
        $parsedUri = [Uri]$BaseUrl
    } catch {
        throw "잘못된 BaseUrl 형식입니다: $BaseUrl"
    }
    $allowedLocalHosts = @("localhost", "127.0.0.1", "host.docker.internal", "perf-backend")
    if ($allowedLocalHosts -notcontains $parsedUri.Host.ToLowerInvariant()) {
        throw "안전 수칙 위반: -Target local에서는 로컬 호스트($($allowedLocalHosts -join ', '))만 허용됩니다. 입력값: $BaseUrl"
    }
}

# -ExtraEnv 우회 방지: 스크립트가 관리하는 대상/토큰 변수와 k6 내장 옵션(K6_*) 덮어쓰기 차단
foreach ($key in $ExtraEnv.Keys) {
    # 키는 환경 변수 이름 형식만 허용. 'BASE_URL=...'처럼 '='·공백을 넣으면 docker -e가 첫 '='에서 이름을 잘라 아래 검사를 우회한다
    if ("$key" -notmatch '^[A-Za-z_][A-Za-z0-9_]*$') {
        throw "안전 수칙 위반: -ExtraEnv 키 '$key'는 영문·숫자·밑줄로만 지정하세요(첫 글자는 영문 또는 밑줄)."
    }
    $k = "$key".ToUpperInvariant()
    if ($k -in @("BASE_URL", "TOKENS_FILE") -or $k.StartsWith("K6_")) {
        throw "안전 수칙 위반: -ExtraEnv로 '$key'는 지정할 수 없습니다. -Target/-BaseUrl 및 허용된 시나리오 변수를 사용하세요."
    }
}

# -Target prod 과부하 방지: VU 최대 3, DURATION 최대 60초로 코드에서 강제
if ($Target -eq "prod") {
    foreach ($kv in $ExtraEnv.GetEnumerator()) {
        $keyUpper = "$($kv.Key)".ToUpperInvariant()
        $valStr = "$($kv.Value)".Trim()
        if ($keyUpper -eq "VUS") {
            $vusNum = 0
            if (-not [int]::TryParse($valStr, [ref]$vusNum) -or $vusNum -lt 1 -or $vusNum -gt 3) {
                throw "안전 수칙 위반: 공용 운영 서버(prod)에서는 VUS를 1~3 범위로만 설정할 수 있습니다. 입력값: $valStr"
            }
        }
        if ($keyUpper -eq "DURATION") {
            if ($valStr -match '^(\d+)s$') {
                $sec = [int]$Matches[1]
                if ($sec -lt 1 -or $sec -gt 60) {
                    throw "안전 수칙 위반: 공용 운영 서버(prod)에서는 DURATION을 60s 이하로만 설정할 수 있습니다. 입력값: $valStr"
                }
            } elseif ($valStr -eq "1m") {
                # 60초 허용
            } else {
                throw "안전 수칙 위반: 공용 운영 서버(prod)에서는 DURATION을 60s(또는 1m) 이하의 초/분 형식으로만 설정할 수 있습니다. 입력값: $valStr"
            }
        }
    }
}

$PerfRoot = Split-Path -Parent $PSScriptRoot
$ResultsDir = Join-Path $PerfRoot "results"
if (-not (Test-Path $ResultsDir)) {
    New-Item -ItemType Directory -Path $ResultsDir | Out-Null
}

$TokensFile = Join-Path $PerfRoot ".tokens.$Target.json"
if (-not (Test-Path $TokensFile)) {
    throw "토큰 파일이 없습니다: $TokensFile. 먼저 .\backend\perf\scripts\issue-tokens.ps1 -Mode $Target 을 실행하세요."
}

$Stamp = Get-Date -Format "yyyyMMdd-HHmmss"
$SummaryOut = "/perf/results/$Script-$Target-$Stamp.summary.json"

$DockerArgs = @("run", "--rm")

# 리눅스/macOS Docker Engine에서 k6 컨테이너(uid 12345)가 마운트된 results/에 쓰지 못하는 권한 문제 방지
if ($IsLinux -or $IsMacOS) {
    $uid = (& id -u).Trim()
    $gid = (& id -g).Trim()
    $DockerArgs += @("--user", "${uid}:${gid}")
}

# local 모드는 compose 네트워크에 붙여 Docker Desktop(Windows/macOS)과 리눅스 Docker Engine 모두에서 perf-backend:8080으로 접근
if ($Target -eq "local" -and -not [string]::IsNullOrWhiteSpace($Network)) {
    $DockerArgs += @("--network", $Network)
}

$DockerArgs += @(
    "-v", "${PerfRoot}:/perf",
    "-e", "BASE_URL=$BaseUrl",
    "-e", "TOKENS_FILE=/perf/.tokens.$Target.json"
)

foreach ($kv in $ExtraEnv.GetEnumerator()) {
    $DockerArgs += @("-e", "$($kv.Key)=$($kv.Value)")
}

$DockerArgs += @(
    $K6Image,
    "run",
    "--summary-export=$SummaryOut",
    "/perf/k6/$Script.js"
)

Write-Host "실행: k6 [$Script] -> $BaseUrl (target=$Target, image=$K6Image)"
& docker @DockerArgs
$exitCode = $LASTEXITCODE
Write-Host "요약 저장: $(Join-Path $ResultsDir "$Script-$Target-$Stamp.summary.json")"
exit $exitCode
