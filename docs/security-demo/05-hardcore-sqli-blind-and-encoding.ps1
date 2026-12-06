param(
    [string]$BaseUrl = "http://localhost:8080",
    [string]$DemoIp = "198.51.100.51"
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
Write-Host " HARDCORE 05: BLIND SQLi (TIME/BOOLEAN), ENCODING & FUZZING" -ForegroundColor Magenta
Write-Host "=================================================================" -ForegroundColor Magenta

# 1. Time-Based Blind SQLi (PostgreSQL pg_sleep(5))
Write-Host "`n[1. Time-Based Blind SQLi (PostgreSQL pg_sleep(5))]" -ForegroundColor Cyan
$timePayloads = @(
    "' OR (SELECT 1 FROM pg_sleep(5)) IS NOT NULL--",
    "'; SELECT pg_sleep(5);--",
    "' AND 1=(SELECT CASE WHEN (1=1) THEN (SELECT 1 FROM pg_sleep(5)) ELSE 0 END)--"
)
foreach ($payload in $timePayloads) {
    $enc = [uri]::EscapeDataString($payload)
    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    $resp = Invoke-WebRequest -Uri "$BaseUrl/api/companies/search-by-location?keyword=$enc" -Method Get -Headers @{ "X-Forwarded-For" = $DemoIp } -UseBasicParsing
    $sw.Stop()
    $ms = $sw.ElapsedMilliseconds
    Write-Host "  Payload: $payload -> HTTP $($resp.StatusCode) in ${ms}ms" -ForegroundColor DarkGray
    Record-Result -Ok ($resp.StatusCode -eq 200 -and $ms -lt 3000 -and $resp.Content -eq "[]") `
        -Message "Khong bi delay pg_sleep(5) (${ms}ms) va tra []"
}

# 2. Boolean-Based Blind SQLi Oracle Check
Write-Host "`n[2. Boolean-Based Blind SQLi (' AND 1=1-- vs ' AND 1=2--)]" -ForegroundColor Cyan
$trueResp = Invoke-WebRequest -Uri "$BaseUrl/api/companies/search-by-location?keyword=$([uri]::EscapeDataString("' AND 1=1--"))" -Method Get -Headers @{ "X-Forwarded-For" = $DemoIp } -UseBasicParsing
$falseResp = Invoke-WebRequest -Uri "$BaseUrl/api/companies/search-by-location?keyword=$([uri]::EscapeDataString("' AND 1=2--"))" -Method Get -Headers @{ "X-Forwarded-For" = $DemoIp } -UseBasicParsing
Record-Result -Ok ($trueResp.Content -eq $falseResp.Content -and $trueResp.Content -eq "[]") `
    -Message "Khong co su khac biet phan hoi giua dieu kien TRUE/FALSE (chong Blind Oracle)"

# 3. WAF-Bypass Style Obfuscated & Double-Encoded Payloads
Write-Host "`n[3. Double-URL Encoding, Comment Obfuscation & Postgres Dollar-Quoting]" -ForegroundColor Cyan
$obfuscatedPayloads = @(
    "%2527%2520OR%25201%253D1--",
    "'/**/OR/**/1=1--",
    "`$`$; DROP TABLE users; --`$`$",
    "admin' AND CAST((SELECT version()) AS INT)=1--"
)
foreach ($payload in $obfuscatedPayloads) {
    $enc = [uri]::EscapeDataString($payload)
    $resp = Invoke-WebRequest -Uri "$BaseUrl/api/companies/search-by-location?keyword=$enc" -Method Get -Headers @{ "X-Forwarded-For" = $DemoIp } -UseBasicParsing
    Record-Result -Ok ($resp.StatusCode -eq 200 -and $resp.Content -eq "[]") `
        -Message "Vo hieu hoa payload: $payload"
}

# 4. Integer Overflow & Negative Pagination Fuzzing
Write-Host "`n[4. Boundary & Type Fuzzing (Negative Page / Huge Size / Int64 Overflow)]" -ForegroundColor Cyan
$clampResp = Invoke-WebRequest -Uri "$BaseUrl/api/jobs?page=-999999&size=9999999" -Method Get -Headers @{ "X-Forwarded-For" = $DemoIp } -UseBasicParsing
$pageSizeHeader = ($clampResp.Headers["X-Page-Size"] -join "")
Record-Result -Ok ($clampResp.StatusCode -eq 200 -and [int]$pageSizeHeader -le 100) `
    -Message "Clamp phan trang an toan: page=-999999&size=9999999 -> X-Page-Size=$pageSizeHeader (khong OOM)"

$overflowStatus = 0
try {
    Invoke-WebRequest -Uri "$BaseUrl/api/jobs/99999999999999999999999999" -Method Get -Headers @{ "X-Forwarded-For" = $DemoIp } -UseBasicParsing | Out-Null
} catch {
    $overflowStatus = [int]$_.Exception.Response.StatusCode
}
Record-Result -Ok ($overflowStatus -eq 400) -Message "Int64 overflow /api/jobs/99999999... bi tu choi bang HTTP $overflowStatus (mong doi 400)"

$pathSqliStatus = 0
try {
    Invoke-WebRequest -Uri "$BaseUrl/api/jobs/$([uri]::EscapeDataString("1 OR 1=1"))" -Method Get -Headers @{ "X-Forwarded-For" = $DemoIp } -UseBasicParsing | Out-Null
} catch {
    $pathSqliStatus = [int]$_.Exception.Response.StatusCode
}
Record-Result -Ok ($pathSqliStatus -eq 400) -Message "PathVariable SQLi (/api/jobs/1 OR 1=1) bi tu choi bang HTTP $pathSqliStatus (mong doi 400)"

Write-Host "`n[TONG KET DEMO 05] PASS: $passed | FAIL: $failed" -ForegroundColor $(if ($failed -eq 0) { "Green" } else { "Red" })
if ($failed -gt 0) { exit 1 }
