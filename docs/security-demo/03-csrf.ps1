param(
    [string]$BaseUrl = "http://localhost:8080",
    [string]$EvilOrigin = "https://evil-attacker.example",
    [string]$DemoIp = "198.51.100.13"
)

$ErrorActionPreference = "Stop"
. "$PSScriptRoot\_demo-ui.ps1"

$passed = 0
$failed = 0

Show-DemoBanner `
    -Title "DEMO 03 | PHÒNG CHỐNG CSRF & KIỂM SOÁT NGUỒN CORS (OWASP A01:2021)" `
    -Subtitle "Giả lập trang web độc hại khác tên miền gửi yêu cầu tạo đơn hàng trái phép" `
    -Target $BaseUrl -DemoIp $DemoIp

# 1. Cross-Origin Preflight (OPTIONS)
Show-ScenarioBox `
    -Code "TC-SEC-08A" `
    -Name "Tấn công CORS khác nguồn từ trang giả mạo ($EvilOrigin)" `
    -Attack "Trang độc hại gửi yêu cầu tiền kiểm OPTIONS tới POST /api/purchases/checkout để xin phép gọi API từ tên miền lạ." `
    -Defense "Chính sách CORS danh sách trắng từ chối mọi nguồn lạ, không cấp tiêu đề Access-Control-Allow-Origin."

Show-ProbeLine "OPTIONS /api/purchases/checkout (Origin: $EvilOrigin)"
try {
    $preflight = Invoke-WebRequest -Uri "$BaseUrl/api/purchases/checkout" `
        -Method Options `
        -Headers @{
            "Origin" = $EvilOrigin
            "Access-Control-Request-Method" = "POST"
            "Access-Control-Request-Headers" = "Content-Type, Authorization"
            "X-Forwarded-For" = $DemoIp
        } -UseBasicParsing
    $acaoRaw = $preflight.Headers["Access-Control-Allow-Origin"]
    $acao = if ($acaoRaw -is [System.Array]) { $acaoRaw -join ", " } else { [string]$acaoRaw }
    $blocked = ($acao -ne $EvilOrigin -and $acao -ne "*")
    Show-StepResult -Ok $blocked -Detail "HTTP $($preflight.StatusCode) | Không cấp Access-Control-Allow-Origin cho nguồn lạ." -Passed ([ref]$passed) -Failed ([ref]$failed)
} catch {
    $statusCode = [int]$_.Exception.Response.StatusCode
    Show-StepResult -Ok ($statusCode -eq 403) -Detail "HTTP $statusCode Forbidden | CORS Preflight bị từ chối vì nguồn ngoài danh sách trắng." -Passed ([ref]$passed) -Failed ([ref]$failed)
}

# 2. Simulated CSRF POST carrying forged cookie but NO Bearer JWT
Show-ScenarioBox `
    -Code "TC-SEC-08B" `
    -Name "Giả lập CSRF POST mang Cookie phiên nhưng không có Bearer JWT" `
    -Attack "Trang giả mạo ép trình duyệt gửi POST /api/purchases/checkout kèm Cookie giả (JSESSIONID/auth) mà không có Authorization: Bearer." `
    -Defense "Kiến trúc Stateless API chỉ xác thực qua tiêu đề Bearer JWT và bỏ qua Cookie, nên từ chối bằng HTTP 401/403."

$payload = '{"planId":1,"paymentMethod":"STRIPE"}'
Show-ProbeLine "POST /api/purchases/checkout (Origin: $EvilOrigin | Cookie: JSESSIONID=forged | Không có Bearer JWT)"
$csrfStatus = 0
try {
    $r = Invoke-WebRequest -Uri "$BaseUrl/api/purchases/checkout" `
        -Method Post `
        -Headers @{
            "Origin" = $EvilOrigin
            "Referer" = "$EvilOrigin/free-gift.html"
            "Cookie" = "JSESSIONID=forged-session-cookie; auth=stolen"
            "X-Forwarded-For" = $DemoIp
        } `
        -ContentType "application/json" `
        -Body $payload -UseBasicParsing
    $csrfStatus = [int]$r.StatusCode
} catch {
    if ($_.Exception.Response) { $csrfStatus = [int]$_.Exception.Response.StatusCode }
}
Show-StepResult -Ok ($csrfStatus -in @(401, 403)) -Detail "HTTP $csrfStatus | Bị chặn hoàn toàn vì API Stateless không chấp nhận Cookie." -Passed ([ref]$passed) -Failed ([ref]$failed)

Write-Host ""
Write-Host "   [Mở trực quan trên trình duyệt cho TC-SEC-08]" -ForegroundColor Cyan
Write-Host "   Mở file docs/security-demo/03-csrf-demo.html (hoặc chạy qua http://127.0.0.1:9999)" -ForegroundColor White
Write-Host "   Kỳ vọng : Cả Form POST lẫn Fetch Cross-Origin đều bị trình duyệt và máy chủ chặn." -ForegroundColor Green

Show-DemoSummary -DemoName "DEMO 03 (CSRF & CORS)" -Passed $passed -Failed $failed
if ($failed -gt 0) { exit 1 }
