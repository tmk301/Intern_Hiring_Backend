param(
    [string]$BaseUrl = "http://localhost:8080",
    [ValidateSet("purchase", "auth")]
    [string]$Tier = "purchase",
    [string]$DemoIp = "198.51.100.14"
)

$ErrorActionPreference = "Stop"
. "$PSScriptRoot\_demo-ui.ps1"

$passed = 0
$failed = 0

function Get-HttpHeaderValue {
    param($Headers, [string]$Name)
    if ($null -eq $Headers) { return "" }
    try {
        $values = $null
        if ($Headers.PSObject.Methods.Name -contains "TryGetValues") {
            if ($Headers.TryGetValues($Name, [ref]$values)) { return ($values -join ", ") }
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
    $expectedLimit = 30
    $totalRequests = 34
    $tierLabel = "Xác thực (Auth)"
} else {
    $targetPath = "/api/purchases/my-orders"
    $expectedLimit = 20
    $totalRequests = 24
    $tierLabel = "Thanh toán (Purchase)"
}

Show-DemoBanner `
    -Title "DEMO 04 | GIỚI HẠN TỐC ĐỘ TRUY CẬP TUẦN TỰ (RATE LIMITING)" `
    -Subtitle "Kiểm chứng tầng lọc chống vét cạn và spam yêu cầu theo ngưỡng $expectedLimit req/phút" `
    -Target "$BaseUrl$targetPath" -DemoIp $DemoIp

Show-ScenarioBox `
    -Code "TC-SEC-10" `
    -Name "Gửi liên tiếp $totalRequests yêu cầu vào tầng $tierLabel (ngưỡng $expectedLimit req/phút)" `
    -Attack "Một IP gửi dồn dập $totalRequests yêu cầu liên tiếp trong cùng cửa sổ 60 giây nhằm vượt giới hạn cho phép." `
    -Defense "Hạn mức X-RateLimit-Remaining giảm dần từ $($expectedLimit - 1) về 0; từ yêu cầu #$($expectedLimit + 1) trả HTTP 429 + Retry-After."

$hit429At = $null
$blockedCount = 0
for ($i = 1; $i -le $totalRequests; $i++) {
    $statusCode = 0
    $limitHeader = ""
    $remainingHeader = ""
    $retryAfterHeader = ""

    try {
        $resp = Invoke-WebRequest -Uri "$BaseUrl$targetPath" -Method Get -Headers @{ "X-Forwarded-For" = $DemoIp } -UseBasicParsing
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
    }

    if ($statusCode -eq 429) {
        if (-not $hit429At) { $hit429At = $i }
        $blockedCount++
        Write-Host ("   ▶ Yêu cầu #{0:D2} -> HTTP {1} TOO MANY REQUESTS | Limit={2} Remaining={3} Retry-After={4}s" -f $i, $statusCode, $limitHeader, $remainingHeader, $retryAfterHeader) -ForegroundColor Red
    } else {
        Write-Host ("   ▶ Yêu cầu #{0:D2} -> HTTP {1} (qua bộ lọc)      | Limit={2} Remaining={3}" -f $i, $statusCode, $limitHeader, $remainingHeader) -ForegroundColor Green
    }
}

$expectedFirst429 = $expectedLimit + 1
$expectedBlocked = $totalRequests - $expectedLimit
Show-StepResult -Ok ($hit429At -eq $expectedFirst429 -and $blockedCount -eq $expectedBlocked) `
    -Detail "Kích hoạt HTTP 429 chính xác từ yêu cầu #$hit429At ($blockedCount/$expectedBlocked yêu cầu vượt ngưỡng bị chặn)." `
    -Passed ([ref]$passed) -Failed ([ref]$failed)

Show-ScenarioBox `
    -Code "EXEMPT" `
    -Name "Kiểm tra điểm giám sát sức khỏe /api/health được miễn trừ Rate Limit" `
    -Attack "Từ chính IP vừa bị chặn HTTP 429, gửi yêu cầu kiểm tra /api/health." `
    -Defense "Hệ thống miễn trừ Rate Limit cho /api/health để bộ giám sát hạ tầng luôn hoạt động."

Show-ProbeLine "GET /api/health (từ cùng IP bị chặn: $DemoIp)"
$health = Invoke-WebRequest -Uri "$BaseUrl/api/health" -Method Get -Headers @{ "X-Forwarded-For" = $DemoIp } -UseBasicParsing
Show-StepResult -Ok ($health.StatusCode -eq 200) -Detail "HTTP $($health.StatusCode) | $($health.Content)" -Passed ([ref]$passed) -Failed ([ref]$failed)

Show-DemoSummary -DemoName "DEMO 04 (RATE LIMITING)" -Passed $passed -Failed $failed
if ($failed -gt 0) { exit 1 }
