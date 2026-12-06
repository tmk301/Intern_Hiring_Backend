param(
    [string]$BaseUrl = "http://localhost:8080",
    [string]$DemoIp = "198.51.100.54",
    [int]$BurstCount = 30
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

Write-Host "=================================================================" -ForegroundColor Magenta
Write-Host " HARDCORE 08: CONCURRENT BURST FLOOD, PATH TRAVERSAL & ISOLATION" -ForegroundColor Magenta
Write-Host "=================================================================" -ForegroundColor Magenta

# 1. Multi-threaded Concurrent Burst (30 parallel requests against 20 req/min purchase tier)
Write-Host "`n[1. Tan cong Race Condition / Burst Flood ($BurstCount luong song song vao tier 20 req/phut)]" -ForegroundColor Cyan
$uniqueIp = "$DemoIp"
$results = 1..$BurstCount | ForEach-Object -Parallel {
    $url = "$using:BaseUrl/api/purchases/my-orders"
    $ip = $using:uniqueIp
    try {
        $resp = Invoke-WebRequest -Uri $url -Method Get -Headers @{ "X-Forwarded-For" = $ip } -UseBasicParsing
        [int]$resp.StatusCode
    } catch {
        if ($_.Exception.Response) { [int]$_.Exception.Response.StatusCode } else { 0 }
    }
} -ThrottleLimit 15

$allowedCount = ($results | Where-Object { $_ -ne 429 -and $_ -ne 0 }).Count
$blockedCount = ($results | Where-Object { $_ -eq 429 }).Count
Write-Host "  Ket qua $BurstCount request song song: Di qua filter=$allowedCount | Bi chan 429=$blockedCount" -ForegroundColor White
Record-Result -Ok ($allowedCount -eq 20 -and $blockedCount -eq ($BurstCount - 20)) `
    -Message "Thread-safe chinh xac tuyet doi: dung 20 request qua filter va $($BurstCount - 20) request bi chan 429 (khong race condition)"

# 2. Tier Isolation & Health Exemption check from the SAME rate-limited IP
Write-Host "`n[2. Kiem tra co lap Tier (IP bi khoa Purchase nhung API public & /api/health van song)]" -ForegroundColor Cyan
$apiResp = Invoke-WebRequest -Uri "$BaseUrl/api/jobs?page=0&size=1" -Method Get -Headers @{ "X-Forwarded-For" = $uniqueIp } -UseBasicParsing
Record-Result -Ok ($apiResp.StatusCode -eq 200) -Message "Tier API (/api/jobs) doc lap voi Tier Purchase -> HTTP $($apiResp.StatusCode)"

$healthResp = Invoke-WebRequest -Uri "$BaseUrl/api/health" -Method Get -Headers @{ "X-Forwarded-For" = $uniqueIp } -UseBasicParsing
Record-Result -Ok ($healthResp.StatusCode -eq 200) -Message "Endpoint giam sat (/api/health) mien tru Rate Limit -> HTTP $($healthResp.StatusCode)"

# 3. Path Traversal & Sensitive File Probing
Write-Host "`n[3. Do quet Path Traversal & file cau hinh nhay cam]" -ForegroundColor Cyan
$traversalPaths = @(
    "/api/jobs/..%2f..%2fetc%2fpasswd",
    "/..%2f..%2fapplication.yml",
    "/.env",
    "/actuator/env",
    "/h2-console"
)
foreach ($p in $traversalPaths) {
    $st = 0
    try {
        $r = Invoke-WebRequest -Uri "$BaseUrl$p" -Method Get -Headers @{ "X-Forwarded-For" = "198.51.100.55" } -UseBasicParsing
        $st = [int]$r.StatusCode
    } catch {
        if ($_.Exception.Response) { $st = [int]$_.Exception.Response.StatusCode }
    }
    Record-Result -Ok ($st -in @(400, 401, 403, 404)) -Message "Probe '$p' bi chan / khong ton tai (HTTP $st)"
}

Write-Host "`n[TONG KET DEMO 08] PASS: $passed | FAIL: $failed" -ForegroundColor $(if ($failed -eq 0) { "Green" } else { "Red" })
if ($failed -gt 0) { exit 1 }
