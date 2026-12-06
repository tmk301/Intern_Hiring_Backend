param(
    [string]$BaseUrl = "http://localhost:8080",
    [string]$CandidateToken = ""
)

$ErrorActionPreference = "Stop"
$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$runTag = (Get-Random -Minimum 100 -Maximum 240)

Write-Host "Kiem tra ket noi Backend ($BaseUrl/api/health)..." -ForegroundColor Cyan
try {
    $health = Invoke-WebRequest -Uri "$BaseUrl/api/health" -Method Get -UseBasicParsing
    Write-Host "Backend san sang (HTTP $($health.StatusCode) - $($health.Content)).`n" -ForegroundColor Green
} catch {
    Write-Host "Khong ket noi duoc $BaseUrl/api/health: $($_.Exception.Message)" -ForegroundColor Red
    exit 1
}

if ($CandidateToken) {
    Write-Host "Kiem tra -CandidateToken qua /api/auth/me..." -ForegroundColor Cyan
    try {
        $me = Invoke-WebRequest -Uri "$BaseUrl/api/auth/me" -Method Get -Headers @{ "Authorization" = "Bearer $CandidateToken" } -UseBasicParsing
        Write-Host "CandidateToken hop le (HTTP $($me.StatusCode)).`n" -ForegroundColor Green
    } catch {
        Write-Host "CANH BAO: -CandidateToken khong phai Supabase Access Token hop le (GET /api/auth/me that bai)." -ForegroundColor Yellow
        Write-Host "Lay dung token tren Frontend (DevTools Console khi da dang nhap):" -ForegroundColor Yellow
        Write-Host "  JSON.parse(localStorage.getItem(Object.keys(localStorage).find(k => k.includes('auth-token')))).access_token`n" -ForegroundColor White
    }
}

$suites = @(
    @{ Name = "05 Blind SQLi & Fuzzing";        Script = "05-hardcore-sqli-blind-and-encoding.ps1"; Args = @{ BaseUrl = $BaseUrl; DemoIp = "198.51.$runTag.1" } },
    @{ Name = "06 JWT Tampering & RBAC";        Script = "06-hardcore-auth-jwt-and-rbac.ps1";       Args = @{ BaseUrl = $BaseUrl; CandidateToken = $CandidateToken; DemoIp = "198.51.$runTag.2" } },
    @{ Name = "07 Payment Fraud & Webhook";     Script = "07-hardcore-payment-fraud-and-webhook.ps1"; Args = @{ BaseUrl = $BaseUrl; CandidateToken = $CandidateToken; DemoIp = "198.51.$runTag.3" } },
    @{ Name = "08 Concurrent Flood & Traversal"; Script = "08-hardcore-concurrency-and-ratelimit.ps1"; Args = @{ BaseUrl = $BaseUrl; DemoIp = "198.51.$runTag.4" } }
)

$summary = @()
foreach ($suite in $suites) {
    $global:LASTEXITCODE = 0
    $argsHash = $suite.Args
    & "$scriptDir\$($suite.Script)" @argsHash
    $ok = ($LASTEXITCODE -eq 0 -or $null -eq $LASTEXITCODE)
    $summary += [PSCustomObject]@{ Suite = $suite.Name; Result = if ($ok) { "PASS" } else { "FAIL" } }
    Write-Host ""
}

Write-Host "=================================================================" -ForegroundColor Cyan
Write-Host " BANG TONG KET BO KICH BAN HARDCORE (IP subnet 198.51.$runTag.x)" -ForegroundColor Cyan
Write-Host "=================================================================" -ForegroundColor Cyan
$summary | Format-Table -AutoSize
