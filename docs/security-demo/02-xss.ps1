param(
    [string]$BaseUrl = "http://localhost:8080",
    [string]$FrontendUrl = "http://localhost:5173",
    [string]$Token = "",
    [string]$DemoIp = "198.51.100.12"
)

$ErrorActionPreference = "Stop"
if ($Token) { $Token = ($Token.Trim() -replace '^(?i)Bearer\s+', '') }
. "$PSScriptRoot\_demo-ui.ps1"

$passed = 0
$failed = 0

Show-DemoBanner `
    -Title "DEMO 02 | PHÒNG CHỐNG XSS & HTTP SECURITY HEADERS (OWASP A03:2021)" `
    -Subtitle "Kiểm tra tiêu đề bảo mật HTTP, Reflected XSS trên API và chặn giao thức javascript:" `
    -Target $BaseUrl -DemoIp $DemoIp

# 1. Security Headers
Show-ScenarioBox `
    -Code "HEADERS" `
    -Name "Kiểm tra bộ HTTP Security Headers phòng chống XSS & Clickjacking" `
    -Attack "Kiểm tra phản hồi HTTP từ máy chủ xem có thiếu CSP, nosniff hay X-Frame-Options cho phép nhúng/thực thi mã độc không." `
    -Defense "Máy chủ bắt buộc gắn đủ 5 tiêu đề bảo mật theo khuyến nghị OWASP Secure Headers."

Show-ProbeLine "GET /api/jobs?page=0&size=1"
$resp = Invoke-WebRequest -Uri "$BaseUrl/api/jobs?page=0&size=1" -Method Get -Headers @{ "X-Forwarded-For" = $DemoIp } -UseBasicParsing
$requiredHeaders = @(
    "Content-Security-Policy",
    "X-Content-Type-Options",
    "X-Frame-Options",
    "Referrer-Policy",
    "Permissions-Policy"
)
foreach ($header in $requiredHeaders) {
    $raw = $resp.Headers[$header]
    $val = if ($raw -is [System.Array]) { $raw -join ", " } else { [string]$raw }
    Show-StepResult -Ok ([bool]$val) -Detail ("{0,-25}: {1}" -f $header, $(if ($val) { $val } else { "(THIẾU)" })) -Passed ([ref]$passed) -Failed ([ref]$failed)
}

# 2. TC-SEC-06 Reflected XSS on API
Show-ScenarioBox `
    -Code "TC-SEC-06" `
    -Name "Reflected XSS trên API JSON và hướng dẫn kiểm chứng trình duyệt" `
    -Attack "Gửi thẻ <script>alert('XSS')</script> và <img src=x onerror=alert(document.cookie)> vào API tìm kiếm." `
    -Defense "API trả về application/json kèm X-Content-Type-Options: nosniff và CSP; React trên Frontend tự mã hóa HTML đầu ra."

$xssPayloads = @(
    "<script>alert('XSS')</script>",
    "<img src=x onerror=alert(document.cookie)>"
)
foreach ($payload in $xssPayloads) {
    $encoded = [uri]::EscapeDataString($payload)
    Show-ProbeLine "GET /api/companies/search-by-location?keyword=$payload"
    $xssResp = Invoke-WebRequest -Uri "$BaseUrl/api/companies/search-by-location?keyword=$encoded" -Method Get -Headers @{ "X-Forwarded-For" = $DemoIp } -UseBasicParsing
    $ctRaw = $xssResp.Headers['Content-Type']
    $ctVal = if ($ctRaw -is [System.Array]) { $ctRaw -join ", " } else { [string]$ctRaw }
    $ok = ($xssResp.StatusCode -eq 200 -and $ctVal -like "*application/json*" -and $xssResp.Content -eq "[]")
    Show-StepResult -Ok $ok -Detail "HTTP $($xssResp.StatusCode) | Content-Type: $ctVal | Body: $($xssResp.Content) (trình duyệt không thực thi JS)" -Passed ([ref]$passed) -Failed ([ref]$failed)
}

# 3. TC-SEC-07 javascript: URI
Show-ScenarioBox `
    -Code "TC-SEC-07" `
    -Name "Chặn XSS qua đường dẫn javascript: trong URL quay về sau thanh toán" `
    -Attack "Cố chèn successUrl='javascript:alert(1)' khi khởi tạo phiên thanh toán Stripe để kích hoạt JS trên trình duyệt nạn nhân." `
    -Defense "Bộ kiểm duyệt URL từ chối mọi giao thức ngoài http/https bằng mã HTTP 400 Bad Request."

if ($Token) {
    $body = @{
        planId = 1
        successUrl = "javascript:alert(1)"
        cancelUrl = "$FrontendUrl/purchase"
    } | ConvertTo-Json
    Show-ProbeLine "POST /api/purchases/stripe/create-checkout-session (successUrl=javascript:alert(1))"
    $statusCode = 0
    try {
        $r = Invoke-WebRequest -Uri "$BaseUrl/api/purchases/stripe/create-checkout-session" `
            -Method Post `
            -Headers @{ "Authorization" = "Bearer $Token"; "X-Forwarded-For" = $DemoIp } `
            -ContentType "application/json" `
            -Body $body -UseBasicParsing
        $statusCode = [int]$r.StatusCode
    } catch {
        if ($_.Exception.Response) { $statusCode = [int]$_.Exception.Response.StatusCode }
    }
    Show-StepResult -Ok ($statusCode -eq 400) -Detail "HTTP $statusCode | Đã chặn giao thức javascript: ngay tại tầng kiểm tra đầu vào." -Passed ([ref]$passed) -Failed ([ref]$failed)
} else {
    Write-Host "   (Bỏ qua bước gọi trực tiếp vì chưa truyền -Token; kiểm thử tự động luôn chạy trong JUnit StripeServiceTests.)" -ForegroundColor Yellow
}

$feDemoUrl = "$FrontendUrl/jobs?keyword=$([uri]::EscapeDataString("<script>alert('XSS')</script>"))"
Write-Host ""
Write-Host "   [Mở trực quan trên trình duyệt cho TC-SEC-06]" -ForegroundColor Cyan
Write-Host "   URL     : $feDemoUrl" -ForegroundColor White
Write-Host "   Kỳ vọng : Không bật hộp thoại alert; chuỗi <script>... chỉ hiển thị dạng văn bản an toàn." -ForegroundColor Green

Show-DemoSummary -DemoName "DEMO 02 (XSS & HEADERS)" -Passed $passed -Failed $failed
if ($failed -gt 0) { exit 1 }
