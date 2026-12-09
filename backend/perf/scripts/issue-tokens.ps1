<#
.SYNOPSIS
  성능 테스트용 ACCESS_TOKEN 및 샘플 리소스 ID 파일(.tokens.<mode>.json)을 생성한다.

.DESCRIPTION
  - local 모드: remake-perf-postgres 컨테이너에서 perf-user-* 계정과 샘플 ID를 조회하고,
    로컬 JWT_SECRET으로 HS256 ACCESS_TOKEN을 즉시 서명해 Rate Limit 없이 최대 150개 계정을 준비한다.
  - 운영 서버 스모크(prod 모드)는 테스트 계정 로그인(T1)으로 토큰을 받았는데, T1을 지우면서(#717) 함께 지웠다.
#>
param(
    [ValidateSet("local")]
    [string]$Mode = "local",

    [int]$Count = 150,

    [string]$JwtSecret = "perf-only-jwt-secret-key-at-least-32-bytes-long!",

    [string]$PgContainer = "remake-perf-postgres"
)

$ErrorActionPreference = "Stop"

$PerfRoot = Split-Path -Parent $PSScriptRoot
$OutFile = Join-Path $PerfRoot ".tokens.$Mode.json"

function ConvertTo-Base64Url([byte[]]$Bytes) {
    return [Convert]::ToBase64String($Bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_')
}

function New-Hs256AccessToken([long]$UserId, [string]$Role, [string]$Secret, [int]$TtlMinutes = 120) {
    $now = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
    $exp = $now + ($TtlMinutes * 60)
    $headerJson = '{"alg":"HS256"}'
    $payloadObj = [ordered]@{
        jti  = [Guid]::NewGuid().ToString()
        sub  = "$UserId"
        role = $Role
        type = "access"
        iat  = $now
        exp  = $exp
    }
    $payloadJson = $payloadObj | ConvertTo-Json -Compress

    $headerB64 = ConvertTo-Base64Url ([System.Text.Encoding]::UTF8.GetBytes($headerJson))
    $payloadB64 = ConvertTo-Base64Url ([System.Text.Encoding]::UTF8.GetBytes($payloadJson))
    $signingInput = "$headerB64.$payloadB64"

    $hmac = [System.Security.Cryptography.HMACSHA256]::new([System.Text.Encoding]::UTF8.GetBytes($Secret))
    try {
        $sigBytes = $hmac.ComputeHash([System.Text.Encoding]::UTF8.GetBytes($signingInput))
    } finally {
        $hmac.Dispose()
    }
    $sigB64 = ConvertTo-Base64Url $sigBytes
    return "$signingInput.$sigB64"
}

if ($Mode -eq "local") {
    $sql = @"
SELECT
    u.id,
    u.provider_user_id,
    COALESCE((SELECT i.id FROM ingredients i WHERE i.user_id = u.id AND i.name = '양파' ORDER BY i.id ASC LIMIT 1), 0) AS onion_id,
    COALESCE((SELECT r.id FROM recipes r WHERE r.user_id = u.id AND r.source = 'QUICK' ORDER BY r.id ASC LIMIT 1), 0) AS recipe_id,
    COALESCE((SELECT sr.id FROM shared_recipes sr WHERE sr.status = 'VISIBLE' ORDER BY sr.id ASC LIMIT 1), 0) AS shared_recipe_id,
    COALESCE((SELECT c.id FROM cart_items c WHERE c.user_id = u.id ORDER BY c.id ASC LIMIT 1), 0) AS cart_item_id
FROM users u
WHERE u.provider = 'KAKAO' AND u.provider_user_id LIKE 'perf-user-%'
ORDER BY u.provider_user_id ASC
LIMIT $Count;
"@

    $rows = docker exec -i $PgContainer psql -U remake_perf -d remake_perf -t -A -F "|" -c $sql
    if ($LASTEXITCODE -ne 0) {
        throw "PostgreSQL 조회 실패: $PgContainer 컨테이너가 실행 중인지 확인하세요."
    }

    $users = @()
    foreach ($line in $rows) {
        $trimmed = $line.Trim()
        if ([string]::IsNullOrWhiteSpace($trimmed)) { continue }
        $parts = $trimmed.Split('|')
        if ($parts.Length -lt 6) { continue }
        $uid = [long]$parts[0]
        $token = New-Hs256AccessToken -UserId $uid -Role "USER" -Secret $JwtSecret -TtlMinutes 120
        $users += [ordered]@{
            userId         = $uid
            loginId        = $parts[1]
            accessToken    = $token
            ingredientId   = [long]$parts[2]
            recipeId       = [long]$parts[3]
            sharedRecipeId = [long]$parts[4]
            cartItemId     = [long]$parts[5]
        }
    }

    if ($users.Count -eq 0) {
        throw "perf-user-* 계정이 없습니다. 먼저 backend/perf/sql/seed_perf.sql을 실행하세요."
    }

    $result = [ordered]@{
        mode        = "local"
        generatedAt = (Get-Date).ToString("o")
        users       = $users
    }
    $json = $result | ConvertTo-Json -Depth 5
    [System.IO.File]::WriteAllText($OutFile, $json, [System.Text.UTF8Encoding]::new($false))
    Write-Host "[local] 토큰 $($users.Count)개 생성 완료 -> $OutFile"
}
