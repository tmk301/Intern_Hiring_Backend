param(
    [string]$BaseUrl = "http://localhost:8080",
    [string]$DemoIp = "198.51.100.51"
)

$ErrorActionPreference = "Stop"
. "$PSScriptRoot\_demo-ui.ps1"

$passed = 0
$failed = 0

Show-DemoBanner `
    -Title "DEMO 05 (NÂNG CAO) | BLIND SQLi, MÃ HÓA LẨN TRÁNH & FUZZING BIÊN" `
    -Subtitle "Kiểm thử Time-Based pg_sleep(5), Boolean Oracle, mã hóa WAF-bypass và tràn kiểu dữ liệu" `
    -Target $BaseUrl -DemoIp $DemoIp

# TC-SEC-03: Time-Based Blind SQLi
Show-ScenarioBox `
    -Code "TC-SEC-03" `
    -Name "Tấn công Time-Based Blind SQLi (hàm trễ pg_sleep(5) của PostgreSQL)" `
    -Attack "Chèn 3 biến thể payload gọi hàm pg_sleep(5) để đo xem CSDL có bị dừng 5 giây hay không." `
    -Defense "Truy vấn tham số hóa không thực thi hàm SQL; thời gian phản hồi phải nhanh (< 3.000 ms) và trả []."

$timePayloads = @(
    "' OR (SELECT 1 FROM pg_sleep(5)) IS NOT NULL--",
    "'; SELECT pg_sleep(5);--",
    "' AND 1=(SELECT CASE WHEN (1=1) THEN (SELECT 1 FROM pg_sleep(5)) ELSE 0 END)--"
)
foreach ($payload in $timePayloads) {
    $enc = [uri]::EscapeDataString($payload)
    Show-ProbeLine "GET /api/companies/search-by-location?keyword=$payload"
    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    $resp = Invoke-WebRequest -Uri "$BaseUrl/api/companies/search-by-location?keyword=$enc" -Method Get -Headers @{ "X-Forwarded-For" = $DemoIp } -UseBasicParsing
    $sw.Stop()
    $ms = $sw.ElapsedMilliseconds
    Show-StepResult -Ok ($resp.StatusCode -eq 200 -and $ms -lt 3000 -and $resp.Content -eq "[]") `
        -Detail "HTTP $($resp.StatusCode) trong ${ms} ms (ngưỡng tấn công 5.000 ms) | Body: $($resp.Content)" `
        -Passed ([ref]$passed) -Failed ([ref]$failed)
}

# TC-SEC-04: Boolean-Based Blind & Encoding evasion
Show-ScenarioBox `
    -Code "TC-SEC-04" `
    -Name "Tấn công Boolean-Based Blind SQLi & Mã hóa lẩn tránh (WAF-Bypass)" `
    -Attack "So sánh phản hồi giữa ' AND 1=1-- (TRUE) và ' AND 1=2-- (FALSE), kèm Double-URL encoding (%2527), comment /**/ và dollar-quoting $$." `
    -Defense "Không tạo khác biệt đúng/sai (Boolean Oracle); mọi biến thể mã hóa đều trả phản hồi đồng nhất []."

Show-ProbeLine "So sánh ' AND 1=1-- với ' AND 1=2--"
$trueResp = Invoke-WebRequest -Uri "$BaseUrl/api/companies/search-by-location?keyword=$([uri]::EscapeDataString("' AND 1=1--"))" -Method Get -Headers @{ "X-Forwarded-For" = $DemoIp } -UseBasicParsing
$falseResp = Invoke-WebRequest -Uri "$BaseUrl/api/companies/search-by-location?keyword=$([uri]::EscapeDataString("' AND 1=2--"))" -Method Get -Headers @{ "X-Forwarded-For" = $DemoIp } -UseBasicParsing
Show-StepResult -Ok ($trueResp.Content -eq $falseResp.Content -and $trueResp.Content -eq "[]") `
    -Detail "Phản hồi nhánh TRUE ($($trueResp.Content)) == nhánh FALSE ($($falseResp.Content)) | Chặn hoàn toàn Blind Oracle." `
    -Passed ([ref]$passed) -Failed ([ref]$failed)

$obfuscatedPayloads = @(
    "%2527%2520OR%25201%253D1--",
    "'/**/OR/**/1=1--",
    "`$`$; DROP TABLE users; --`$`$",
    "admin' AND CAST((SELECT version()) AS INT)=1--"
)
foreach ($payload in $obfuscatedPayloads) {
    $enc = [uri]::EscapeDataString($payload)
    Show-ProbeLine "Payload lẩn tránh: $payload"
    $resp = Invoke-WebRequest -Uri "$BaseUrl/api/companies/search-by-location?keyword=$enc" -Method Get -Headers @{ "X-Forwarded-For" = $DemoIp } -UseBasicParsing
    Show-StepResult -Ok ($resp.StatusCode -eq 200 -and $resp.Content -eq "[]") `
        -Detail "HTTP $($resp.StatusCode) | Vô hiệu hóa hoàn toàn, trả $($resp.Content)." `
        -Passed ([ref]$passed) -Failed ([ref]$failed)
}

# TC-SEC-05: Boundary & Type Fuzzing
Show-ScenarioBox `
    -Code "TC-SEC-05" `
    -Name "Fuzzing biên kiểu dữ liệu, tràn số 64-bit và phân trang cực lớn" `
    -Attack "Gửi page=-999999&size=9999999 để gây tràn RAM (OOM), gửi ID vượt giới hạn Int64 và chuỗi '1 OR 1=1' vào /api/jobs/{id}." `
    -Defense "Tự kẹp kích thước trang tối đa 100 bản ghi; từ chối sai kiểu/tràn số bằng HTTP 400 (không sinh HTTP 500)."

Show-ProbeLine "GET /api/jobs?page=-999999&size=9999999"
$clampResp = Invoke-WebRequest -Uri "$BaseUrl/api/jobs?page=-999999&size=9999999" -Method Get -Headers @{ "X-Forwarded-For" = $DemoIp } -UseBasicParsing
$pageSizeHeader = ($clampResp.Headers["X-Page-Size"] -join "")
Show-StepResult -Ok ($clampResp.StatusCode -eq 200 -and [int]$pageSizeHeader -le 100) `
    -Detail "HTTP $($clampResp.StatusCode) | Đã kẹp an toàn về X-Page-Size=$pageSizeHeader (chống OOM)." `
    -Passed ([ref]$passed) -Failed ([ref]$failed)

Show-ProbeLine "GET /api/jobs/99999999999999999999999999 (Int64 Overflow)"
$overflowStatus = 0
try {
    Invoke-WebRequest -Uri "$BaseUrl/api/jobs/99999999999999999999999999" -Method Get -Headers @{ "X-Forwarded-For" = $DemoIp } -UseBasicParsing | Out-Null
} catch {
    $overflowStatus = [int]$_.Exception.Response.StatusCode
}
Show-StepResult -Ok ($overflowStatus -eq 400) `
    -Detail "HTTP $overflowStatus Bad Request | Tràn số 64-bit bị từ chối sạch (không HTTP 500)." `
    -Passed ([ref]$passed) -Failed ([ref]$failed)

Show-ProbeLine "GET /api/jobs/1 OR 1=1"
$pathSqliStatus = 0
try {
    Invoke-WebRequest -Uri "$BaseUrl/api/jobs/$([uri]::EscapeDataString('1 OR 1=1'))" -Method Get -Headers @{ "X-Forwarded-For" = $DemoIp } -UseBasicParsing | Out-Null
} catch {
    $pathSqliStatus = [int]$_.Exception.Response.StatusCode
}
Show-StepResult -Ok ($pathSqliStatus -eq 400) `
    -Detail "HTTP $pathSqliStatus Bad Request | PathVariable SQLi bị chặn sớm ở tầng ràng buộc kiểu." `
    -Passed ([ref]$passed) -Failed ([ref]$failed)

Show-DemoSummary -DemoName "DEMO 05 (BLIND SQLi & FUZZING)" -Passed $passed -Failed $failed
if ($failed -gt 0) { exit 1 }
