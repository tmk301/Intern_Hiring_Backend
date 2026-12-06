param(
    [string]$BaseUrl = "http://localhost:8080",
    [ValidateSet("purchase", "auth")]
    [string]$Tier = "purchase",
    [string]$DemoIp = "198.51.100.14"
)

$ErrorActionPreference = "Stop"

function Get-HttpHeaderValue {
    param($Headers, [string]$Name)
    if ($null -eq $Headers) { return "" }
    try {
        $values = $null
        if ($Headers.PSObject.Methods.Name -contains "TryGetValues") {
            if ($Headers.TryGetValues($Name, [ref]$values)) {
                return ($values -join ", ")
            }
            return ""
        }
        $val = $Headers[$Name]
        if ($val -is [System.Array]) { return ($val -join ", ") }
        return [string]$val
    } catch {
        return ""
    }
}

if ($Tier -eq "auth") {
    $targetPath = "/api/auth/me"
    $method = "Get"
    $expectedLimit = 30
    $totalRequests = 34
} else {
    $targetPath = "/api/purchases/my-orders"
    $method = "Get"
    $expectedLimit = 20
    $totalRequests = 24
}

Write-Host "============================================================" -ForegroundColor Magenta
Write-Host " DEMO 04: RATE LIMITING DEFENSE ($Tier tier -> limit $expectedLimit req/min)" -ForegroundColor Magenta
Write-Host " Target: $BaseUrl$targetPath | Demo IP: $DemoIp" -ForegroundColor Magenta
Write-Host "============================================================" -ForegroundColor Magenta

$hit429At = $null
for ($i = 1; $i -le $totalRequests; $i++) {
    $statusCode = 0
    $limitHeader = ""
    $remainingHeader = ""
    $retryAfterHeader = ""
    $bodyText = ""

    try {
        $resp = Invoke-WebRequest -Uri "$BaseUrl$targetPath" -Method $method -Headers @{ "X-Forwarded-For" = $DemoIp } -UseBasicParsing
        $statusCode = [int]$resp.StatusCode
        $limitHeader = Get-HttpHeaderValue -Headers $resp.Headers -Name "X-RateLimit-Limit"
        $remainingHeader = Get-HttpHeaderValue -Headers $resp.Headers -Name "X-RateLimit-Remaining"
    } catch {
        $errResp = $_.Exception.Response
        if ($errResp) {
            $statusCode = [int]$errResp.StatusCode
            $limitHeader = Get-HttpHeaderValue -Headers $errResp.Headers -Name "X-RateLimit-Limit"
            $remainingHeader = Get-HttpHeaderValue -Headers $errResp.Headers -Name "X-RateLimit-Remaining"
            $retryAfterHeader = Get-HttpHeaderValue -Headers $errResp.Headers -Name "Retry-After"
        }
        if ($_.ErrorDetails -and $_.ErrorDetails.Message) {
            $bodyText = $_.ErrorDetails.Message
        }
    }

    if ($statusCode -eq 429) {
        if (-not $hit429At) { $hit429At = $i }
        Write-Host ("  Req #{0:D2} -> HTTP {1} TOO MANY REQUESTS | Limit={2} Remaining={3} Retry-After={4}s | {5}" -f $i, $statusCode, $limitHeader, $remainingHeader, $retryAfterHeader, $bodyText) -ForegroundColor Red
    } else {
        Write-Host ("  Req #{0:D2} -> HTTP {1} | Limit={2} Remaining={3}" -f $i, $statusCode, $limitHeader, $remainingHeader) -ForegroundColor Green
    }
}

Write-Host "`n[Kiem tra endpoint mien tru /api/health tu cung IP bi chan]" -ForegroundColor Cyan
$health = Invoke-WebRequest -Uri "$BaseUrl/api/health" -Method Get -Headers @{ "X-Forwarded-For" = $DemoIp } -UseBasicParsing
Write-Host "  GET /api/health -> HTTP $($health.StatusCode) ($($health.Content))" -ForegroundColor Green

if ($hit429At) {
    Write-Host "`n[KET LUAN] RateLimitingFilter da kich hoat chinh xac tu request #$hit429At (HTTP 429 + Retry-After)." -ForegroundColor Green
} else {
    Write-Host "`n[CANH BAO] Chua thay HTTP 429 — kiem tra lai RATE_LIMIT_ENABLED trong application.yml." -ForegroundColor Yellow
}
