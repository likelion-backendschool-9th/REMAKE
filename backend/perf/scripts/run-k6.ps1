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

    [hashtable]$ExtraEnv = @{}
)

$ErrorActionPreference = "Stop"

if ($Target -eq "prod" -and $Script -ne "baseline") {
    throw "안전 수칙 위반: 공용 운영 서버(prod)에서는 'baseline' 스모크 스크립트만 허용됩니다. 고부하/스파이크/동시성/업로드 테스트는 local(2GB Docker)에서만 실행하세요."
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

if ([string]::IsNullOrWhiteSpace($BaseUrl)) {
    $BaseUrl = if ($Target -eq "prod") { "https://remake.newlecture.com" } else { "http://host.docker.internal:18080" }
}

$Stamp = Get-Date -Format "yyyyMMdd-HHmmss"
$SummaryOut = "/perf/results/$Script-$Target-$Stamp.summary.json"

$DockerArgs = @(
    "run", "--rm",
    "-v", "${PerfRoot}:/perf",
    "-e", "BASE_URL=$BaseUrl",
    "-e", "TOKENS_FILE=/perf/.tokens.$Target.json"
)

foreach ($kv in $ExtraEnv.GetEnumerator()) {
    $DockerArgs += @("-e", "$($kv.Key)=$($kv.Value)")
}

$DockerArgs += @(
    "grafana/k6:latest",
    "run",
    "--summary-export=$SummaryOut",
    "/perf/k6/$Script.js"
)

Write-Host "실행: k6 [$Script] -> $BaseUrl (target=$Target)"
& docker @DockerArgs
$exitCode = $LASTEXITCODE
Write-Host "요약 저장: $(Join-Path $ResultsDir "$Script-$Target-$Stamp.summary.json")"
exit $exitCode
