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
    try {
        $resp = Invoke-WebRequest -Uri $Uri -Method Get -Headers @{ "X-Forwarded-For" = $DemoIp } -UseBasicParsing
        return @{ Status = [int]$resp.StatusCode; Content = $resp.Content }
    } catch {
        $status = if ($_.Exception.Response) { [int]$_.Exception.Response.StatusCode } else { 0 }
        return @{ Status = $status; Content = "" }
    }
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
Show-StepResult -Ok ($r1.Status -eq 200 -and $r1.Content -eq "[]") -Detail "HTTP $($r1.Status) | Body: $($r1.Content) (không lộ dữ liệu)." -Passed ([ref]$passed) -Failed ([ref]$failed)

$union = "' UNION SELECT id, email, password FROM users--"
Show-ProbeLine "GET /api/companies/search-by-location?keyword=$union"
$r2 = Invoke-Probe -Uri "$BaseUrl/api/companies/search-by-location?keyword=$([uri]::EscapeDataString($union))"
Show-StepResult -Ok ($r2.Status -eq 200 -and $r2.Content -eq "[]") -Detail "HTTP $($r2.Status) | Body: $($r2.Content) (không trích xuất được bảng users)." -Passed ([ref]$passed) -Failed ([ref]$failed)

# TC-SEC-02: Stacked Query DROP TABLE + Integrity check
Show-ScenarioBox `
    -Code "TC-SEC-02" `
    -Name "SQL Injection xếp chồng lệnh phá hủy (Stacked Query DROP TABLE)" `
    -Attack "Chèn lệnh '; DROP TABLE jobs;-- vào tham số tìm kiếm để xóa bảng tin tuyển dụng, sau đó truy vấn lại /api/jobs." `
    -Defense "Chuỗi bị vô hiệu hóa thành tham số văn bản; bảng jobs vẫn nguyên vẹn sau khi tấn công."

$stacked = "'; DROP TABLE jobs;--"
Show-ProbeLine "GET /api/companies/search-by-location?keyword=$stacked"
$r3 = Invoke-Probe -Uri "$BaseUrl/api/companies/search-by-location?keyword=$([uri]::EscapeDataString($stacked))"
Show-StepResult -Ok ($r3.Status -eq 200 -and $r3.Content -eq "[]") -Detail "HTTP $($r3.Status) | Payload bị vô hiệu hóa, trả $($r3.Content)." -Passed ([ref]$passed) -Failed ([ref]$failed)

Show-ProbeLine "Đối chiếu toàn vẹn: GET /api/jobs?page=0&size=5"
$after = Invoke-Probe -Uri "$BaseUrl/api/jobs?page=0&size=5"
Show-StepResult -Ok ($after.Status -eq 200 -and $after.Content.Length -eq $baseline.Content.Length) -Detail "HTTP $($after.Status) | Bảng jobs còn nguyên vẹn ($($after.Content.Length) ký tự khớp với mốc ban đầu)." -Passed ([ref]$passed) -Failed ([ref]$failed)

# PathVariable SQLi
Show-ScenarioBox `
    -Code "TC-SEC-05" `
    -Name "Chèn SQL vào tham số đường dẫn kiểu số nguyên (Path Variable)" `
    -Attack "Gửi GET /api/jobs/1 OR 1=1 vào tham số định danh số nguyên để cố phá điều kiện WHERE." `
    -Defense "Tầng ép kiểu từ chối sớm với HTTP 400 Bad Request, không sinh lỗi HTTP 500 hay lộ cấu trúc CSDL."

Show-ProbeLine "GET /api/jobs/1 OR 1=1"
$r4 = Invoke-Probe -Uri "$BaseUrl/api/jobs/$([uri]::EscapeDataString('1 OR 1=1'))"
Show-StepResult -Ok ($r4.Status -eq 400) -Detail "HTTP $($r4.Status) Bad Request | Đã chặn sớm trước khi chạm tới cơ sở dữ liệu." -Passed ([ref]$passed) -Failed ([ref]$failed)

Show-DemoSummary -DemoName "DEMO 01 (SQL INJECTION)" -Passed $passed -Failed $failed
if ($failed -gt 0) { exit 1 }
