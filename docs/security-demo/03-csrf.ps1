param(
    [string]$BaseUrl = "http://localhost:8080",
    [string]$EvilOrigin = "https://evil-attacker.example",
    [string]$DemoIp = "198.51.100.13"
)

$ErrorActionPreference = "Stop"

Write-Host "============================================================" -ForegroundColor Magenta
Write-Host " DEMO 03: CSRF & CORS ORIGIN DEFENSE ($BaseUrl)" -ForegroundColor Magenta
Write-Host "============================================================" -ForegroundColor Magenta

# 1. Cross-Origin Preflight (OPTIONS) from untrusted origin
Write-Host "`n[1. CORS Preflight tu trang gia mao: $EvilOrigin]" -ForegroundColor Cyan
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
    if ($acao -eq $EvilOrigin -or $acao -eq "*") {
        Write-Host "  [FAIL] Server cho phep origin gia mao: $acao" -ForegroundColor Red
    } else {
        Write-Host "  [OK] Khong cap Access-Control-Allow-Origin cho $EvilOrigin (Status $($preflight.StatusCode))" -ForegroundColor Green
    }
} catch {
    $statusCode = [int]$_.Exception.Response.StatusCode
    Write-Host "  [OK] CORS Preflight bi tu choi bang HTTP $statusCode (Origin khong nam trong whitelist)" -ForegroundColor Green
}

# 2. Simulated CSRF POST carrying forged cookie but NO Authorization: Bearer JWT
Write-Host "`n[2. Gia lap CSRF POST kem Cookie gia mao (khong co Bearer JWT)]" -ForegroundColor Cyan
$payload = '{"planId":1,"paymentMethod":"STRIPE"}'
try {
    Invoke-WebRequest -Uri "$BaseUrl/api/purchases/checkout" `
        -Method Post `
        -Headers @{
            "Origin" = $EvilOrigin
            "Referer" = "$EvilOrigin/free-gift.html"
            "Cookie" = "JSESSIONID=forged-session-cookie; auth=stolen"
            "X-Forwarded-For" = $DemoIp
        } `
        -ContentType "application/json" `
        -Body $payload -UseBasicParsing | Out-Null
    Write-Host "  [FAIL] Request CSRF da di qua!" -ForegroundColor Red
} catch {
    $statusCode = [int]$_.Exception.Response.StatusCode
    Write-Host "  [OK] Bi chan bang HTTP $statusCode (API Stateless bat buoc Bearer JWT, bo qua Cookie)" -ForegroundColor Green
}

Write-Host "`n[3. Demo truc quan bang trinh duyet]" -ForegroundColor Cyan
Write-Host "  Mo file docs/security-demo/03-csrf-demo.html de bam thu tan cong Form POST & Fetch Cross-Origin." -ForegroundColor White
