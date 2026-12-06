param(
    [string]$BaseUrl = "http://localhost:8080",
    [string]$FrontendUrl = "http://localhost:5173",
    [string]$Token = "",
    [string]$DemoIp = "198.51.100.12"
)

$ErrorActionPreference = "Stop"

Write-Host "============================================================" -ForegroundColor Magenta
Write-Host " DEMO 02: XSS & SECURITY HEADERS DEFENSE ($BaseUrl)" -ForegroundColor Magenta
Write-Host "============================================================" -ForegroundColor Magenta

# 1. Verify Security Headers on Backend response
Write-Host "`n[1. Kiem tra HTTP Security Headers chong XSS & Clickjacking]" -ForegroundColor Cyan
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
    if ($val) {
        Write-Host ("  [OK] {0,-26}: {1}" -f $header, $val) -ForegroundColor Green
    } else {
        Write-Host ("  [MISSING] {0}" -f $header) -ForegroundColor Red
    }
}

# 2. Send Reflected XSS payloads to JSON API endpoint
Write-Host "`n[2. Gui payload Reflected XSS vao API JSON]" -ForegroundColor Cyan
$xssPayloads = @(
    "<script>alert('XSS')</script>",
    "<img src=x onerror=alert(document.cookie)>"
)
foreach ($payload in $xssPayloads) {
    $encoded = [uri]::EscapeDataString($payload)
    $xssResp = Invoke-WebRequest -Uri "$BaseUrl/api/companies/search-by-location?keyword=$encoded" -Method Get -Headers @{ "X-Forwarded-For" = $DemoIp } -UseBasicParsing
    Write-Host "  Payload      : $payload" -ForegroundColor DarkGray
    Write-Host "  Status       : $($xssResp.StatusCode)" -ForegroundColor Green
    $ctRaw = $xssResp.Headers['Content-Type']
    $ctVal = if ($ctRaw -is [System.Array]) { $ctRaw -join ", " } else { [string]$ctRaw }
    Write-Host "  Content-Type : $ctVal (nosniff -> trinh duyet khong thuc thi HTML/JS)"
    Write-Host "  Body         : $($xssResp.Content)"
}

# 3. Test javascript: URI injection in Stripe redirect URL (when Bearer token is supplied)
Write-Host "`n[3. Thu chen javascript:alert(1) vao successUrl cua Stripe Checkout]" -ForegroundColor Cyan
if ($Token) {
    $body = @{
        planId = 1
        successUrl = "javascript:alert(1)"
        cancelUrl = "$FrontendUrl/purchase"
    } | ConvertTo-Json
    try {
        Invoke-WebRequest -Uri "$BaseUrl/api/purchases/stripe/create-checkout-session" `
            -Method Post `
            -Headers @{ "Authorization" = "Bearer $Token"; "X-Forwarded-For" = $DemoIp } `
            -ContentType "application/json" `
            -Body $body -UseBasicParsing | Out-Null
        Write-Host "  [CANH BAO] Request khong bi chan!" -ForegroundColor Red
    } catch {
        $statusCode = [int]$_.Exception.Response.StatusCode
        Write-Host "  [OK] Bi chan bang HTTP $statusCode (StripeService.validateReturnUrl tu choi scheme javascript:)" -ForegroundColor Green
    }
} else {
    Write-Host "  (Bo qua live API vi chua truyen -Token; co the chay JUnit minh chung truc tiep:)" -ForegroundColor Yellow
    Write-Host "  .\gradlew.bat test --tests com.internhiring.backend.service.StripeServiceTests --tests com.internhiring.backend.service.EmailServiceTests" -ForegroundColor DarkGray
}

# 4. Browser demo URL for Frontend React auto-escaping
$feDemoUrl = "$FrontendUrl/jobs?keyword=$([uri]::EscapeDataString("<script>alert('XSS')</script>"))"
Write-Host "`n[4. Huong dan demo tren trinh duyet (Frontend React)]" -ForegroundColor Cyan
Write-Host "  Mo URL: $feDemoUrl" -ForegroundColor White
Write-Host "  Ky vong: Khong hien popup alert, chuoi payload hien thi dang text an toan." -ForegroundColor Green
