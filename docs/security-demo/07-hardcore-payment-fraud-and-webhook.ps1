param(
    [string]$BaseUrl = "http://localhost:8080",
    [string]$CandidateToken = "",
    [string]$DemoIp = "198.51.100.53"
)

$ErrorActionPreference = "Stop"
$passed = 0
$failed = 0

function Record-Result {
    param([bool]$Ok, [string]$Message)
    if ($Ok) {
        $script:passed++
        Write-Host "  [PASS] $Message" -ForegroundColor Green
    } else {
        $script:failed++
        Write-Host "  [FAIL] $Message" -ForegroundColor Red
    }
}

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

Write-Host "=================================================================" -ForegroundColor Magenta
Write-Host " HARDCORE 07: PAYMENT FRAUD, WEBHOOK FORGERY & OPEN REDIRECT" -ForegroundColor Magenta
Write-Host "=================================================================" -ForegroundColor Magenta

# Fake paid checkout.session.completed event payload
$forgedWebhookPayload = '{"id":"evt_forged_999","type":"checkout.session.completed","data":{"object":{"id":"cs_forged_999","object":"checkout.session","payment_status":"paid","amount_total":99000,"currency":"vnd","client_reference_id":"ORD-FAKE-001","metadata":{"planId":"1","orderCode":"ORD-FAKE-001"}}}}'

# 1. Forged Stripe Webhook WITHOUT Stripe-Signature header
Write-Host "`n[1. Gia mao Stripe Webhook 'paid' KHONG co chu ky Stripe-Signature]" -ForegroundColor Cyan
$r1 = Send-JsonPost -Uri "$BaseUrl/api/purchases/stripe/webhook" -Headers @{ "X-Forwarded-For" = $DemoIp } -Body $forgedWebhookPayload
Record-Result -Ok ($r1.Status -in @(400, 401, 403, 500)) `
    -Message "Webhook khong chu ky bi tu choi bang HTTP $($r1.Status) (fail-closed, khong kich hoat goi)"

# 2. Forged Stripe Webhook WITH fake HMAC-SHA256 signature
Write-Host "`n[2. Gia mao Stripe Webhook 'paid' voi chu ky HMAC-SHA256 gia]" -ForegroundColor Cyan
$fakeTimestamp = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
$r2 = Send-JsonPost -Uri "$BaseUrl/api/purchases/stripe/webhook" -Headers @{
    "Stripe-Signature" = "t=$fakeTimestamp,v1=0000000000000000000000000000000000000000000000000000000000000000"
    "X-Forwarded-For" = $DemoIp
} -Body $forgedWebhookPayload
Record-Result -Ok ($r2.Status -in @(400, 401, 403, 500)) `
    -Message "Webhook sai chu ky HMAC bi tu choi bang HTTP $($r2.Status)"

# 3. Replay Attack with stale timestamp (old signature from year 2020)
Write-Host "`n[3. Replay Attack Stripe Webhook voi timestamp qua han (nam 2020)]" -ForegroundColor Cyan
$r3 = Send-JsonPost -Uri "$BaseUrl/api/purchases/stripe/webhook" -Headers @{
    "Stripe-Signature" = "t=1577836800,v1=deadbeefdeadbeefdeadbeefdeadbeefdeadbeefdeadbeefdeadbeefdeadbeef"
    "X-Forwarded-For" = $DemoIp
} -Body $forgedWebhookPayload
Record-Result -Ok ($r3.Status -in @(400, 401, 403, 500)) `
    -Message "Webhook replay timestamp cu bi tu choi bang HTTP $($r3.Status)"

# 4. Attempt to abuse disabled /api/purchases/simulate-payment
Write-Host "`n[4. Thu khai thac endpoint thanh toan gia lap /api/purchases/simulate-payment]" -ForegroundColor Cyan
$simHeaders = @{ "X-Forwarded-For" = $DemoIp }
if ($CandidateToken) { $simHeaders["Authorization"] = "Bearer $CandidateToken" }
$r4 = Send-JsonPost -Uri "$BaseUrl/api/purchases/simulate-payment" -Headers $simHeaders -Body '{"orderCode":"ORD-FAKE-001","success":true}'
Record-Result -Ok ($r4.Status -in @(401, 403)) `
    -Message "Endpoint simulate-payment bi khoa bang HTTP $($r4.Status)"

# 5. Open Redirect, Userinfo Spoofing & javascript: URI injection on Stripe Checkout Session
Write-Host "`n[5. Tan cong Open Redirect & javascript: XSS tren successUrl/cancelUrl]" -ForegroundColor Cyan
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
        $body = @{ planId = 1; successUrl = $badUrl; cancelUrl = "http://localhost:5173/purchase" } | ConvertTo-Json
        $r5 = Send-JsonPost -Uri "$BaseUrl/api/purchases/stripe/create-checkout-session" -Headers @{
            "Authorization" = "Bearer $CandidateToken"
            "X-Forwarded-For" = $DemoIp
        } -Body $body
        $hint = if ($r5.Status -eq 403) { " (token khong hop le hoac het han -> hay lay Supabase access_token)" } else { "" }
        Record-Result -Ok ($r5.Status -eq 400) -Message "Chan successUrl doc hai '$badUrl' bang HTTP $($r5.Status)$hint"
    }
} else {
    Write-Host "  (Chua truyen -CandidateToken -> bo qua live test Open Redirect; chay JUnit kiem chung tu dong:)" -ForegroundColor Yellow
    Write-Host "  .\gradlew.bat test --tests com.internhiring.backend.service.StripeServiceTests --tests com.internhiring.backend.service.PurchaseServiceTests" -ForegroundColor DarkGray
}

Write-Host "`n[TONG KET DEMO 07] PASS: $passed | FAIL: $failed" -ForegroundColor $(if ($failed -eq 0) { "Green" } else { "Red" })
if ($failed -gt 0) { exit 1 }
