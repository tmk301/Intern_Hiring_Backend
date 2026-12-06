param(
    [string]$BaseUrl = "http://localhost:8080",
    [string]$FrontendUrl = "http://localhost:5173",
    [string]$Token = ""
)

$ErrorActionPreference = "Stop"
$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path

Write-Host "Kiem tra ket noi Backend ($BaseUrl/api/health)..." -ForegroundColor Cyan
try {
    $health = Invoke-WebRequest -Uri "$BaseUrl/api/health" -Method Get -UseBasicParsing
    Write-Host "Backend san sang (HTTP $($health.StatusCode) - $($health.Content))." -ForegroundColor Green
} catch {
    Write-Host "Khong ket noi duoc $BaseUrl/api/health: $($_.Exception.Message)" -ForegroundColor Red
    Write-Host "Hay chay './gradlew bootRun' (hoac khoi dong lai sau khi build HealthController)." -ForegroundColor Yellow
    exit 1
}

& "$scriptDir\01-sql-injection.ps1" -BaseUrl $BaseUrl
Write-Host ""
& "$scriptDir\02-xss.ps1" -BaseUrl $BaseUrl -FrontendUrl $FrontendUrl -Token $Token
Write-Host ""
& "$scriptDir\03-csrf.ps1" -BaseUrl $BaseUrl
Write-Host ""
& "$scriptDir\04-rate-limiting.ps1" -BaseUrl $BaseUrl -Tier purchase
