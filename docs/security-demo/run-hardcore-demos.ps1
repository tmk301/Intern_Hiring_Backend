param(
    [string]$BaseUrl = "http://localhost:8080",
    [string]$FrontendUrl = "http://localhost:5173",
    [string]$CandidateToken = "",
    [switch]$StepPause
)

$ErrorActionPreference = "Stop"
if ($CandidateToken) { $CandidateToken = ($CandidateToken.Trim() -replace '^(?i)Bearer\s+', '') }
$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
. "$scriptDir\_demo-ui.ps1"

$runTag = (Get-Random -Minimum 100 -Maximum 240)

Show-DemoBanner `
    -Title "BỘ DEMO BẢO MẬT NÂNG CAO (05–08) — HARDCORE SECURITY SUITE" `
    -Subtitle "Blind SQLi, JWT alg:none & RBAC, Webhook Forgery/Open Redirect, 30-Thread Burst & Path Traversal" `
    -Target $BaseUrl -DemoIp "198.51.$runTag.x"

Write-Host "`nKiểm tra kết nối máy chủ Backend ($BaseUrl/api/health)..." -ForegroundColor Cyan
try {
    $health = Invoke-WebRequest -Uri "$BaseUrl/api/health" -Method Get -UseBasicParsing
    Write-Host "  [OK] Máy chủ sẵn sàng (HTTP $($health.StatusCode) - $($health.Content))." -ForegroundColor Green
} catch {
    Write-Host "  [LỖI] Không kết nối được $BaseUrl/api/health: $($_.Exception.Message)" -ForegroundColor Red
    exit 1
}

if ($CandidateToken) {
    Write-Host "`nKiểm tra -CandidateToken qua /api/auth/me..." -ForegroundColor Cyan
    try {
        $me = Invoke-WebRequest -Uri "$BaseUrl/api/auth/me" -Method Get -Headers @{ "Authorization" = "Bearer $CandidateToken" } -UseBasicParsing
        Write-Host "  [OK] CandidateToken hợp lệ (HTTP $($me.StatusCode))." -ForegroundColor Green
    } catch {
        Write-Host "  [CẢNH BÁO] -CandidateToken không phải Supabase Access Token hợp lệ (GET /api/auth/me thất bại)." -ForegroundColor Yellow
        Write-Host "  Lấy đúng token trên Frontend (DevTools Console khi đã đăng nhập):" -ForegroundColor Yellow
        Write-Host "    JSON.parse(localStorage.getItem(Object.keys(localStorage).find(k => k.includes('auth-token')))).access_token" -ForegroundColor White
    }
}

$suites = @(
    @{ Name = "05 Blind SQLi & Fuzzing";         Codes = "TC-SEC-03, TC-SEC-04, TC-SEC-05"; Script = "05-hardcore-sqli-blind-and-encoding.ps1"; Args = @{ BaseUrl = $BaseUrl; DemoIp = "198.51.$runTag.1" } },
    @{ Name = "06 JWT Tampering & RBAC";         Codes = "TC-SEC-09";                       Script = "06-hardcore-auth-jwt-and-rbac.ps1";       Args = @{ BaseUrl = $BaseUrl; CandidateToken = $CandidateToken; DemoIp = "198.51.$runTag.2" } },
    @{ Name = "07 Payment Fraud & Webhook";      Codes = "TC-PAY-08, TC-PAY-10, TC-SEC-07"; Script = "07-hardcore-payment-fraud-and-webhook.ps1"; Args = @{ BaseUrl = $BaseUrl; FrontendUrl = $FrontendUrl; CandidateToken = $CandidateToken; DemoIp = "198.51.$runTag.3" } },
    @{ Name = "08 Concurrent Flood & Traversal"; Codes = "TC-SEC-11, TC-SEC-12";            Script = "08-hardcore-concurrency-and-ratelimit.ps1"; Args = @{ BaseUrl = $BaseUrl; DemoIp = "198.51.$runTag.4" } }
)

$summary = @()
for ($idx = 0; $idx -lt $suites.Count; $idx++) {
    $suite = $suites[$idx]
    $global:LASTEXITCODE = 0
    $argsHash = $suite.Args
    & "$scriptDir\$($suite.Script)" @argsHash
    $ok = ($LASTEXITCODE -eq 0 -or $null -eq $LASTEXITCODE)
    $summary += [PSCustomObject]@{
        "Bộ Demo"     = $suite.Name
        "Mã Báo Cáo"  = $suite.Codes
        "Kết Quả"     = if ($ok) { "ĐẠT" } else { "LỖI" }
    }
    if ($StepPause -and $idx -lt ($suites.Count - 1)) {
        Write-Host ""
        Read-Host "Nhấn Enter để chuyển sang bộ demo tiếp theo ($($suites[$idx + 1].Name))" | Out-Null
    }
}

Write-Host ""
Write-Host "==========================================================================" -ForegroundColor Cyan
Write-Host "  BẢNG TỔNG KẾT BỘ DEMO NÂNG CAO (IP subnet 198.51.$runTag.x)" -ForegroundColor Cyan
Write-Host "==========================================================================" -ForegroundColor Cyan
$summary | Format-Table -AutoSize
