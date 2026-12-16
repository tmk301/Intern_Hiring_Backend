param(
    [string]$BaseUrl = "http://localhost:8080",
    [string]$FrontendUrl = "http://localhost:5173",
    [string]$CandidateToken = "",
    [string]$DemoIp = "198.51.100.53"
)

$ErrorActionPreference = "Stop"
if ($CandidateToken) { $CandidateToken = ($CandidateToken.Trim() -replace '^(?i)Bearer\s+', '') }
. "$PSScriptRoot\_demo-ui.ps1"

$passed = 0
$failed = 0

function Send-JsonPost {
    param([string]$Uri, [hashtable]$Headers, [string]$Body)
    try {
        $r = Invoke-WebRequest -Uri $Uri -Method Post -Headers $Headers -ContentType "application/json" -Body $Body -UseBasicParsing
        return @{ Status = [int]$r.StatusCode; Body = $r.Content }
    } catch {
        $status = if ($_.Exception.Response) { [int]$_.Exception.Response.StatusCode } else { 0 }
        $msg = if ($_.ErrorDetails -and $_.ErrorDetails.Message) { $_.ErrorDetails.Message } else { $_.Exception.Message }
        return @{ Status = $status; Body = $msg }
    }
}

Show-DemoBanner `
    -Title "DEMO 07 (NÂNG CAO) | CHỐNG GIAN LẬN THANH TOÁN, WEBHOOK & OPEN REDIRECT" `
    -Subtitle "Kiểm chứng chữ ký HMAC-SHA256, chống phát lại, khóa thanh toán giả lập và lọc URL chuyển hướng" `
    -Target $BaseUrl -DemoIp $DemoIp

$forgedWebhookPayload = '{"id":"evt_forged_999","type":"checkout.session.completed","data":{"object":{"id":"cs_forged_999","object":"checkout.session","payment_status":"paid","amount_total":99000,"currency":"vnd","client_reference_id":"ORD-FAKE-001","metadata":{"planId":"1","orderCode":"ORD-FAKE-001"}}}}'

# TC-PAY-08: Forged Stripe Webhooks (No sig / Fake HMAC / Stale timestamp Replay)
Show-ScenarioBox `
    -Code "TC-PAY-08" `
    -Name "Tấn công giả mạo thông báo thanh toán thành công (Stripe Webhook Forgery & Replay)" `
    -Attack "Gửi 3 gói tin sự kiện giả 'checkout.session.completed (paid)' tới /api/purchases/stripe/webhook: (1) thiếu chữ ký, (2) chữ ký HMAC giả, (3) phát lại dấu thời gian cũ năm 2020." `
    -Defense "Nguyên tắc Fail-Closed xác thực chữ ký HMAC-SHA256 kèm dung sai thời gian từ chối tuyệt đối cả 3 gói tin, không kích hoạt gói thành viên."

Show-ProbeLine "1) POST /api/purchases/stripe/webhook (KHÔNG có tiêu đề Stripe-Signature)"
$r1 = Send-JsonPost -Uri "$BaseUrl/api/purchases/stripe/webhook" -Headers @{ "X-Forwarded-For" = $DemoIp } -Body $forgedWebhookPayload
Show-StepResult -Ok ($r1.Status -in @(400, 401, 403, 500)) -Detail "HTTP $($r1.Status) | Từ chối gói tin không chữ ký (fail-closed)." -Passed ([ref]$passed) -Failed ([ref]$failed)

$fakeTimestamp = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
Show-ProbeLine "2) POST /api/purchases/stripe/webhook (Stripe-Signature mang HMAC giả 0000...)"
$r2 = Send-JsonPost -Uri "$BaseUrl/api/purchases/stripe/webhook" -Headers @{
    "Stripe-Signature" = "t=$fakeTimestamp,v1=0000000000000000000000000000000000000000000000000000000000000000"
    "X-Forwarded-For" = $DemoIp
} -Body $forgedWebhookPayload
Show-StepResult -Ok ($r2.Status -in @(400, 401, 403, 500)) -Detail "HTTP $($r2.Status) | Từ chối gói tin sai chữ ký HMAC-SHA256." -Passed ([ref]$passed) -Failed ([ref]$failed)

Show-ProbeLine "3) POST /api/purchases/stripe/webhook (Replay dấu thời gian t=1577836800 năm 2020)"
$r3 = Send-JsonPost -Uri "$BaseUrl/api/purchases/stripe/webhook" -Headers @{
    "Stripe-Signature" = "t=1577836800,v1=deadbeefdeadbeefdeadbeefdeadbeefdeadbeefdeadbeefdeadbeefdeadbeef"
    "X-Forwarded-For" = $DemoIp
} -Body $forgedWebhookPayload
Show-StepResult -Ok ($r3.Status -in @(400, 401, 403, 500)) -Detail "HTTP $($r3.Status) | Từ chối gói tin phát lại quá ngưỡng thời gian." -Passed ([ref]$passed) -Failed ([ref]$failed)

# TC-PAY-10: Disabled simulate-payment
Show-ScenarioBox `
    -Code "TC-PAY-10" `
    -Name "Khai thác điểm cuối thanh toán giả lập (/api/purchases/simulate-payment)" `
    -Attack "Gửi trực tiếp POST /api/purchases/simulate-payment với {orderCode:'ORD-FAKE-001', success:true} để tự đánh dấu đơn hoàn tất." `
    -Defense "Cờ vô hiệu hóa mặc định khóa hoàn toàn chức năng mô phỏng ở tầng máy chủ (HTTP 401/403)."

$simHeaders = @{ "X-Forwarded-For" = $DemoIp }
if ($CandidateToken) { $simHeaders["Authorization"] = "Bearer $CandidateToken" }
Show-ProbeLine "POST /api/purchases/simulate-payment ({orderCode: 'ORD-FAKE-001', success: true})"
$r4 = Send-JsonPost -Uri "$BaseUrl/api/purchases/simulate-payment" -Headers $simHeaders -Body '{"orderCode":"ORD-FAKE-001","success":true}'
Show-StepResult -Ok ($r4.Status -in @(401, 403)) -Detail "HTTP $($r4.Status) | Đã khóa hoàn toàn thanh toán giả lập." -Passed ([ref]$passed) -Failed ([ref]$failed)

# TC-SEC-07: Open Redirect & javascript: URI
Show-ScenarioBox `
    -Code "TC-SEC-07" `
    -Name "Tấn công Open Redirect, giả mạo Userinfo (@) & chèn javascript: vào URL thanh toán" `
    -Attack "Gửi 5 URL độc hại vào successUrl khi tạo phiên Stripe Checkout để đánh lừa chuyển hướng nạn nhân sang trang lừa đảo." `
    -Defense "Bộ kiểm duyệt URL từ chối mọi giao thức ngoài http/https, cấm phần tử @ và chỉ chấp nhận tên miền trong whitelist (HTTP 400)."

if ($CandidateToken) {
    $spoofedUserInfo = "https://" + "localhost:5173" + "@" + "evil.example/phish"
    $badUrls = @(
        "https://evil.example/phish",
        $spoofedUserInfo,
        "https://localhost:5173.evil.example/phish",
        "javascript:alert(1)",
        "//evil.example/phish"
    )
    foreach ($badUrl in $badUrls) {
        Show-ProbeLine "POST /api/purchases/stripe/create-checkout-session (successUrl='$badUrl')"
        $body = @{ planId = 1; successUrl = $badUrl; cancelUrl = "$($FrontendUrl.TrimEnd('/'))/purchase" } | ConvertTo-Json
        $r5 = Send-JsonPost -Uri "$BaseUrl/api/purchases/stripe/create-checkout-session" -Headers @{
            "Authorization" = "Bearer $CandidateToken"
            "X-Forwarded-For" = $DemoIp
        } -Body $body
        $hint = if ($r5.Status -eq 403) { " (lưu ý: cần truyền Supabase access_token còn hạn)" } else { "" }
        Show-StepResult -Ok ($r5.Status -eq 400) -Detail "HTTP $($r5.Status) | Đã chặn URL độc hại '$badUrl'.$hint" -Passed ([ref]$passed) -Failed ([ref]$failed)
    }
} else {
    Write-Host "   (Chưa truyền -CandidateToken nên bỏ qua gọi trực tiếp 5 URL; có thể truyền -CandidateToken khi demo hoặc xem JUnit StripeServiceTests.)" -ForegroundColor Yellow
}

Show-DemoSummary -DemoName "DEMO 07 (PAYMENT FRAUD & WEBHOOK)" -Passed $passed -Failed $failed
if ($failed -gt 0) { exit 1 }
