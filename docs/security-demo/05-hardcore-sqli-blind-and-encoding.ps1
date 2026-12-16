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
    $resp = Invoke-SafeGetProbe -Uri "$BaseUrl/api/companies/search-by-location?keyword=$enc" -Headers @{ "X-Forwarded-For" = $DemoIp }
    $sw.Stop()
    $ms = $sw.ElapsedMilliseconds
    $ok = ($ms -lt 3000) -and (($resp.Status -eq 200 -and $resp.Content -eq "[]") -or $resp.IsEdgeWaf)
    $detail = if ($resp.IsEdgeWaf) {
        "HTTP 403 trong ${ms} ms (ngưỡng tấn công 5.000 ms) | Edge WAF (Cloudflare) chặn sớm ở tầng biên (CF-RAY=$($resp.CfRay))."
    } else {
        "HTTP $($resp.Status) trong ${ms} ms (ngưỡng tấn công 5.000 ms) | Body: $($resp.Content)"
    }
    Show-StepResult -Ok $ok -Detail $detail -Passed ([ref]$passed) -Failed ([ref]$failed)
}

# TC-SEC-04: Boolean-Based Blind & Encoding evasion
Show-ScenarioBox `
    -Code "TC-SEC-04" `
    -Name "Tấn công Boolean-Based Blind SQLi & Mã hóa lẩn tránh (WAF-Bypass)" `
    -Attack "So sánh phản hồi giữa ' AND 1=1-- (TRUE) và ' AND 1=2-- (FALSE), kèm Double-URL encoding (%2527), comment /**/ và dollar-quoting `$`$." `
    -Defense "Không tạo khác biệt đúng/sai (Boolean Oracle); mọi biến thể đều bị Edge WAF chặn HTTP 403 hoặc trả phản hồi đồng nhất []."

Show-ProbeLine "So sánh ' AND 1=1-- với ' AND 1=2--"
$trueResp = Invoke-SafeGetProbe -Uri "$BaseUrl/api/companies/search-by-location?keyword=$([uri]::EscapeDataString("' AND 1=1--"))" -Headers @{ "X-Forwarded-For" = $DemoIp }
$falseResp = Invoke-SafeGetProbe -Uri "$BaseUrl/api/companies/search-by-location?keyword=$([uri]::EscapeDataString("' AND 1=2--"))" -Headers @{ "X-Forwarded-For" = $DemoIp }
$boolBothEmpty = ($trueResp.Status -eq 200 -and $falseResp.Status -eq 200 -and $trueResp.Content -eq "[]" -and $falseResp.Content -eq "[]")
$boolBothWaf = ($trueResp.IsEdgeWaf -and $falseResp.IsEdgeWaf)
$boolDetail = if ($boolBothWaf) {
    "Cả nhánh TRUE và FALSE đều bị Edge WAF (Cloudflare) chặn HTTP 403 đồng nhất | Chặn hoàn toàn Blind Oracle."
} else {
    "Nhánh TRUE (HTTP $($trueResp.Status), $($trueResp.Content)) vs nhánh FALSE (HTTP $($falseResp.Status), $($falseResp.Content)) | Chặn hoàn toàn Blind Oracle."
}
Show-StepResult -Ok ($boolBothEmpty -or $boolBothWaf) -Detail $boolDetail -Passed ([ref]$passed) -Failed ([ref]$failed)

$obfuscatedPayloads = @(
    "%2527%2520OR%25201%253D1--",
    "'/**/OR/**/1=1--",
    "`$`$; DROP TABLE users; --`$`$",
    "admin' AND CAST((SELECT version()) AS INT)=1--"
)
foreach ($payload in $obfuscatedPayloads) {
    $enc = [uri]::EscapeDataString($payload)
    Show-ProbeLine "Payload lẩn tránh: $payload"
    $resp = Invoke-SafeGetProbe -Uri "$BaseUrl/api/companies/search-by-location?keyword=$enc" -Headers @{ "X-Forwarded-For" = $DemoIp }
    $ok = ($resp.Status -eq 200 -and $resp.Content -eq "[]") -or $resp.IsEdgeWaf
    $detail = if ($resp.IsEdgeWaf) {
        "HTTP 403 | Edge WAF (Cloudflare) chặn sớm ở tầng biên (CF-RAY=$($resp.CfRay))."
    } else {
        "HTTP $($resp.Status) | Vô hiệu hóa hoàn toàn, trả $($resp.Content)."
    }
    Show-StepResult -Ok $ok -Detail $detail -Passed ([ref]$passed) -Failed ([ref]$failed)
}

# TC-SEC-05: Boundary & Type Fuzzing
Show-ScenarioBox `
    -Code "TC-SEC-05" `
    -Name "Fuzzing biên kiểu dữ liệu, tràn số 64-bit và phân trang cực lớn" `
    -Attack "Gửi page=-999999&size=9999999 để gây tràn RAM (OOM), gửi ID vượt giới hạn Int64 và chuỗi '1 OR 1=1' vào /api/jobs/{id}." `
    -Defense "Tự kẹp kích thước trang tối đa 100 bản ghi; từ chối sai kiểu/tràn số bằng HTTP 400 hoặc Edge WAF 403 (không sinh HTTP 500)."

Show-ProbeLine "GET /api/jobs?page=-999999&size=9999999"
$clampResp = Invoke-SafeGetProbe -Uri "$BaseUrl/api/jobs?page=-999999&size=9999999" -Headers @{ "X-Forwarded-For" = $DemoIp }
$pageSizeHeader = $clampResp.PageSize
$clampOk = ($clampResp.Status -eq 200 -and $pageSizeHeader -match '^\d+$' -and [int]$pageSizeHeader -le 100)
Show-StepResult -Ok $clampOk `
    -Detail "HTTP $($clampResp.Status) | Đã kẹp an toàn về X-Page-Size=$pageSizeHeader (chống OOM)." `
    -Passed ([ref]$passed) -Failed ([ref]$failed)

Show-ProbeLine "GET /api/jobs/99999999999999999999999999 (Int64 Overflow)"
$overflowResp = Invoke-SafeGetProbe -Uri "$BaseUrl/api/jobs/99999999999999999999999999" -Headers @{ "X-Forwarded-For" = $DemoIp }
Show-StepResult -Ok ($overflowResp.Status -eq 400) `
    -Detail "HTTP $($overflowResp.Status) Bad Request | Tràn số 64-bit bị từ chối sạch (không HTTP 500)." `
    -Passed ([ref]$passed) -Failed ([ref]$failed)

Show-ProbeLine "GET /api/jobs/1 OR 1=1"
$pathSqliResp = Invoke-SafeGetProbe -Uri "$BaseUrl/api/jobs/$([uri]::EscapeDataString('1 OR 1=1'))" -Headers @{ "X-Forwarded-For" = $DemoIp }
$pathOk = ($pathSqliResp.Status -eq 400) -or $pathSqliResp.IsEdgeWaf
$pathDetail = if ($pathSqliResp.IsEdgeWaf) {
    "HTTP 403 | Edge WAF (Cloudflare) chặn sớm PathVariable SQLi ở tầng biên (CF-RAY=$($pathSqliResp.CfRay))."
} else {
    "HTTP $($pathSqliResp.Status) Bad Request | PathVariable SQLi bị chặn sớm ở tầng ràng buộc kiểu."
}
Show-StepResult -Ok $pathOk -Detail $pathDetail -Passed ([ref]$passed) -Failed ([ref]$failed)

Show-DemoSummary -DemoName "DEMO 05 (BLIND SQLi & FUZZING)" -Passed $passed -Failed $failed
if ($failed -gt 0) { exit 1 }
