param(
    [string]$BaseUrl = "http://localhost:8080",
    [string]$FrontendUrl = "http://localhost:5173",
    [string]$Token = "",
    [switch]$StepPause
)

$ErrorActionPreference = "Stop"
if ($Token) { $Token = ($Token.Trim() -replace '^(?i)Bearer\s+', '') }
$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
. "$scriptDir\_demo-ui.ps1"

$runTag = (Get-Random -Minimum 10 -Maximum 99)

Show-DemoBanner `
    -Title "BỘ DEMO BẢO MẬT CƠ BẢN (01–04) — OWASP TOP 10" `
    -Subtitle "Kiểm chứng trực tiếp: SQL Injection, XSS & Headers, CSRF/CORS và Rate Limiting" `
    -Target $BaseUrl -DemoIp "198.51.$runTag.x"

Write-Host "`nKiểm tra kết nối máy chủ Backend ($BaseUrl/api/health)..." -ForegroundColor Cyan
try {
    $health = Invoke-WebRequest -Uri "$BaseUrl/api/health" -Method Get -UseBasicParsing
    Write-Host "  [OK] Máy chủ sẵn sàng (HTTP $($health.StatusCode) - $($health.Content))." -ForegroundColor Green
} catch {
    Write-Host "  [LỖI] Không kết nối được $BaseUrl/api/health: $($_.Exception.Message)" -ForegroundColor Red
    Write-Host "  Hãy chạy '.\gradlew.bat bootRun' trước khi chạy demo." -ForegroundColor Yellow
    exit 1
}

$suites = @(
    @{ Name = "01 SQL Injection";   Codes = "TC-SEC-01, TC-SEC-02, TC-SEC-05"; Script = "01-sql-injection.ps1"; Args = @{ BaseUrl = $BaseUrl; DemoIp = "198.51.$runTag.1" } },
    @{ Name = "02 XSS & Headers";   Codes = "TC-SEC-06, TC-SEC-07";            Script = "02-xss.ps1";           Args = @{ BaseUrl = $BaseUrl; FrontendUrl = $FrontendUrl; Token = $Token; DemoIp = "198.51.$runTag.2" } },
    @{ Name = "03 CSRF & CORS";     Codes = "TC-SEC-08";                       Script = "03-csrf.ps1";          Args = @{ BaseUrl = $BaseUrl; DemoIp = "198.51.$runTag.3" } },
    @{ Name = "04 Rate Limiting";   Codes = "TC-SEC-10";                       Script = "04-rate-limiting.ps1"; Args = @{ BaseUrl = $BaseUrl; Tier = "purchase"; DemoIp = "198.51.$runTag.4" } }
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
Write-Host "  BẢNG TỔNG KẾT BỘ DEMO CƠ BẢN (IP subnet 198.51.$runTag.x)" -ForegroundColor Cyan
Write-Host "==========================================================================" -ForegroundColor Cyan
$summary | Format-Table -AutoSize
