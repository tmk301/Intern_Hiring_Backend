param(
    [string]$BaseUrl = "http://localhost:8080",
    [string]$DemoIp = "198.51.100.11"
)

$ErrorActionPreference = "Stop"
. "$PSScriptRoot\_demo-ui.ps1"

$passed = 0
$failed = 0

function Invoke-Probe {
    param([string]$Uri)
    return Invoke-SafeGetProbe -Uri $Uri -Headers @{ "X-Forwarded-For" = $DemoIp }
}

Show-DemoBanner `
    -Title "DEMO 01 | PHÒNG CHỐNG SQL INJECTION CƠ BẢN (OWASP A03:2021)" `
    -Subtitle "Kiểm chứng truy vấn tham số hóa, chống xếp chồng lệnh và ép kiểu tham số đường dẫn" `
    -Target $BaseUrl -DemoIp $DemoIp

# Baseline
Show-ScenarioBox `
    -Code "BASELINE" `
    -Name "Ghi nhận trạng thái bình thường của bảng tin tuyển dụng" `
    -Attack "Gửi truy vấn hợp lệ GET /api/jobs?page=0&size=5 trước khi tấn công để làm mốc đối chiếu." `
    -Defense "Hệ thống trả về HTTP 200 và danh sách dữ liệu bình thường."

Show-ProbeLine "GET /api/jobs?page=0&size=5"
$baseline = Invoke-Probe -Uri "$BaseUrl/api/jobs?page=0&size=5"
Show-StepResult -Ok ($baseline.Status -eq 200) -Detail "HTTP $($baseline.Status) | Dữ liệu mốc sẵn sàng ($($baseline.Content.Length) ký tự)." -Passed ([ref]$passed) -Failed ([ref]$failed)

# TC-SEC-01: Tautology & UNION SELECT
Show-ScenarioBox `
    -Code "TC-SEC-01" `
    -Name "SQL Injection cổ điển (Tautology & UNION SELECT)" `
    -Attack "Chèn mệnh đề ' OR '1'='1 và ' UNION SELECT id, email, password FROM users-- vào ô tìm kiếm nhằm trích xuất toàn bộ dữ liệu hoặc bảng users." `
    -Defense "Truy vấn tham số hóa (Parameterized Query) coi toàn bộ payload là chuỗi chữ thường, trả HTTP 200 kèm mảng rỗng []."

$tautology = "' OR '1'='1"
Show-ProbeLine "GET /api/companies/search-by-location?keyword=$tautology"
$r1 = Invoke-Probe -Uri "$BaseUrl/api/companies/search-by-location?keyword=$([uri]::EscapeDataString($tautology))"
$r1Ok = ($r1.Status -eq 200 -and $r1.Content -eq "[]") -or $r1.IsEdgeWaf
$r1Detail = if ($r1.IsEdgeWaf) { "HTTP 403 | Edge WAF (Cloudflare) chặn sớm ở tầng biên (CF-RAY=$($r1.CfRay))." } else { "HTTP $($r1.Status) | Body: $($r1.Content) (Parameterized Query vô hiệu hóa, không lộ dữ liệu)." }
Show-StepResult -Ok $r1Ok -Detail $r1Detail -Passed ([ref]$passed) -Failed ([ref]$failed)

$union = "' UNION SELECT id, email, password FROM users--"
Show-ProbeLine "GET /api/companies/search-by-location?keyword=$union"
$r2 = Invoke-Probe -Uri "$BaseUrl/api/companies/search-by-location?keyword=$([uri]::EscapeDataString($union))"
$r2Ok = ($r2.Status -eq 200 -and $r2.Content -eq "[]") -or $r2.IsEdgeWaf
$r2Detail = if ($r2.IsEdgeWaf) { "HTTP 403 | Edge WAF (Cloudflare) chặn sớm ở tầng biên (CF-RAY=$($r2.CfRay))." } else { "HTTP $($r2.Status) | Body: $($r2.Content) (không trích xuất được bảng users)." }
Show-StepResult -Ok $r2Ok -Detail $r2Detail -Passed ([ref]$passed) -Failed ([ref]$failed)

# TC-SEC-02: Stacked Query DROP TABLE + Integrity check
Show-ScenarioBox `
    -Code "TC-SEC-02" `
    -Name "SQL Injection xếp chồng lệnh phá hủy (Stacked Query DROP TABLE)" `
    -Attack "Chèn lệnh '; DROP TABLE jobs;-- vào tham số tìm kiếm để xóa bảng tin tuyển dụng, sau đó truy vấn lại /api/jobs." `
    -Defense "Edge WAF (Production) chặn HTTP 403 hoặc Parameterized Query vô hiệu hóa thành tham số văn bản; bảng jobs vẫn nguyên vẹn."

$stacked = "'; DROP TABLE jobs;--"
Show-ProbeLine "GET /api/companies/search-by-location?keyword=$stacked"
$r3 = Invoke-Probe -Uri "$BaseUrl/api/companies/search-by-location?keyword=$([uri]::EscapeDataString($stacked))"
$r3Ok = ($r3.Status -eq 200 -and $r3.Content -eq "[]") -or $r3.IsEdgeWaf
$r3Detail = if ($r3.IsEdgeWaf) { "HTTP 403 | Edge WAF (Cloudflare) chặn sớm lệnh DROP TABLE ở tầng biên (CF-RAY=$($r3.CfRay))." } else { "HTTP $($r3.Status) | Payload bị vô hiệu hóa, trả $($r3.Content)." }
Show-StepResult -Ok $r3Ok -Detail $r3Detail -Passed ([ref]$passed) -Failed ([ref]$failed)

Show-ProbeLine "Đối chiếu toàn vẹn: GET /api/jobs?page=0&size=5"
$after = Invoke-Probe -Uri "$BaseUrl/api/jobs?page=0&size=5"
Show-StepResult -Ok ($after.Status -eq 200 -and $after.Content.Length -eq $baseline.Content.Length) -Detail "HTTP $($after.Status) | Bảng jobs còn nguyên vẹn ($($after.Content.Length) ký tự khớp với mốc ban đầu)." -Passed ([ref]$passed) -Failed ([ref]$failed)

# PathVariable SQLi
Show-ScenarioBox `
    -Code "TC-SEC-05" `
    -Name "Chèn SQL vào tham số đường dẫn kiểu số nguyên (Path Variable)" `
    -Attack "Gửi GET /api/jobs/1 OR 1=1 vào tham số định danh số nguyên để cố phá điều kiện WHERE." `
    -Defense "Edge WAF (Production) chặn HTTP 403 hoặc tầng ép kiểu Spring từ chối HTTP 400 Bad Request, không sinh lỗi HTTP 500."

Show-ProbeLine "GET /api/jobs/1 OR 1=1"
$r4 = Invoke-Probe -Uri "$BaseUrl/api/jobs/$([uri]::EscapeDataString('1 OR 1=1'))"
$r4Ok = ($r4.Status -eq 400) -or $r4.IsEdgeWaf
$r4Detail = if ($r4.IsEdgeWaf) { "HTTP 403 | Edge WAF (Cloudflare) chặn sớm ở tầng biên trước khi chạm ứng dụng (CF-RAY=$($r4.CfRay))." } else { "HTTP $($r4.Status) Bad Request | Đã chặn sớm tại tầng ép kiểu trước khi chạm cơ sở dữ liệu." }
Show-StepResult -Ok $r4Ok -Detail $r4Detail -Passed ([ref]$passed) -Failed ([ref]$failed)

Show-DemoSummary -DemoName "DEMO 01 (SQL INJECTION)" -Passed $passed -Failed $failed
if ($failed -gt 0) { exit 1 }
