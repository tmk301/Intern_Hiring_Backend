param(
    [string]$BaseUrl = "http://localhost:8080",
    [string]$CandidateToken = "",
    [string]$DemoIp = "198.51.100.52"
)

$ErrorActionPreference = "Stop"
if ($CandidateToken) { $CandidateToken = ($CandidateToken.Trim() -replace '^(?i)Bearer\s+', '') }
. "$PSScriptRoot\_demo-ui.ps1"

$passed = 0
$failed = 0

function ConvertTo-Base64Url {
    param([string]$Text)
    $bytes = [System.Text.Encoding]::UTF8.GetBytes($Text)
    return [Convert]::ToBase64String($bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_')
}

function Get-StatusCodeForRequest {
    param([string]$Method, [string]$Uri, [hashtable]$Headers, [string]$Body = "")
    try {
        if ($Body) {
            $r = Invoke-WebRequest -Uri $Uri -Method $Method -Headers $Headers -ContentType "application/json" -Body $Body -UseBasicParsing
        } else {
            $r = Invoke-WebRequest -Uri $Uri -Method $Method -Headers $Headers -UseBasicParsing
        }
        return [int]$r.StatusCode
    } catch {
        if ($_.Exception.Response) {
            return [int]$_.Exception.Response.StatusCode
        }
        throw
    }
}

Show-DemoBanner `
    -Title "DEMO 06 (NÂNG CAO) | GIẢ MẠO JWT & LEO THANG ĐẶC QUYỀN RBAC" `
    -Subtitle "Thử thuật toán alg:none, chữ ký HS256 giả, token rác 4 KB và xâm nhập 6 tuyến quản trị" `
    -Target $BaseUrl -DemoIp $DemoIp

# 1. Forged alg:none JWT
Show-ScenarioBox `
    -Code "TC-SEC-09A" `
    -Name "Tấn công hạ cấp thuật toán JWT alg:none giả mạo vai trò ADMIN" `
    -Attack "Tự tạo JWT không chữ ký (alg:none) khai báo email=admin@intern-hiring.com, role=ADMIN để gọi /api/auth/me và /api/admin/users." `
    -Defense "Máy chủ không tin claim tự khai báo, bắt buộc xác minh qua dịch vụ định danh và từ chối bằng HTTP 401/403."

$algNoneHeader = ConvertTo-Base64Url '{"alg":"none","typ":"JWT"}'
$fakeAdminPayload = ConvertTo-Base64Url '{"sub":"00000000-0000-0000-0000-000000000001","email":"admin@intern-hiring.com","role":"ADMIN","exp":2999999999}'
$forgedAlgNoneToken = "$algNoneHeader.$fakeAdminPayload."

Show-ProbeLine "GET /api/auth/me (Bearer JWT alg:none giả ADMIN)"
$statusAuthMe = Get-StatusCodeForRequest -Method "Get" -Uri "$BaseUrl/api/auth/me" -Headers @{ "Authorization" = "Bearer $forgedAlgNoneToken"; "X-Forwarded-For" = $DemoIp }
Show-StepResult -Ok ($statusAuthMe -eq 401) -Detail "HTTP $statusAuthMe Unauthorized | Từ chối hoàn toàn JWT alg:none." -Passed ([ref]$passed) -Failed ([ref]$failed)

Show-ProbeLine "GET /api/admin/users (Bearer JWT alg:none giả ADMIN)"
$statusAdminUsers = Get-StatusCodeForRequest -Method "Get" -Uri "$BaseUrl/api/admin/users" -Headers @{ "Authorization" = "Bearer $forgedAlgNoneToken"; "X-Forwarded-For" = $DemoIp }
Show-StepResult -Ok ($statusAdminUsers -in @(401, 403)) -Detail "HTTP $statusAdminUsers | Chặn truy cập danh sách người dùng." -Passed ([ref]$passed) -Failed ([ref]$failed)

# 2. Tampered HS256 JWT + 4KB Garbage Token
Show-ScenarioBox `
    -Code "TC-SEC-09B" `
    -Name "Tấn công JWT ký giả HS256 & Fuzzing chuỗi Bearer rác dài 4 KB" `
    -Attack "Gửi JWT ký bằng chữ ký giả để đọc nhật ký kiểm toán (/api/admin/audit-logs) và gửi chuỗi Bearer rác 4.096 ký tự để thử gây lỗi 500." `
    -Defense "Tầng lọc xác thực từ chối gọn bằng HTTP 401/403 mà không phát sinh ngoại lệ hệ thống."

$hs256Header = ConvertTo-Base64Url '{"alg":"HS256","typ":"JWT"}'
$fakeSig = ConvertTo-Base64Url 'forged-signature-bytes-00000000'
$tamperedJwt = "$hs256Header.$fakeAdminPayload.$fakeSig"

Show-ProbeLine "GET /api/admin/audit-logs (JWT chữ ký HS256 giả)"
$statusTampered = Get-StatusCodeForRequest -Method "Get" -Uri "$BaseUrl/api/admin/audit-logs" -Headers @{ "Authorization" = "Bearer $tamperedJwt"; "X-Forwarded-For" = $DemoIp }
Show-StepResult -Ok ($statusTampered -in @(401, 403)) -Detail "HTTP $statusTampered | Chặn JWT chữ ký giả truy cập audit logs." -Passed ([ref]$passed) -Failed ([ref]$failed)

$oversizedToken = "A" * 4096
Show-ProbeLine "GET /api/auth/me (Authorization: Bearer <4.096 ký tự rác>)"
$statusOversized = Get-StatusCodeForRequest -Method "Get" -Uri "$BaseUrl/api/auth/me" -Headers @{ "Authorization" = "Bearer $oversizedToken"; "X-Forwarded-For" = $DemoIp }
Show-StepResult -Ok ($statusOversized -eq 401) -Detail "HTTP $statusOversized Unauthorized | Xử lý token rác 4 KB an toàn (không HTTP 500)." -Passed ([ref]$passed) -Failed ([ref]$failed)

# 3. RBAC Matrix
$testHeaders = @{ "X-Forwarded-For" = $DemoIp }
$actorLabel = "Khách chưa đăng nhập (Guest)"
if ($CandidateToken) {
    $testHeaders["Authorization"] = "Bearer $CandidateToken"
    $actorLabel = "Ứng viên đăng nhập thật (CANDIDATE)"
}

Show-ScenarioBox `
    -Code "TC-SEC-09C" `
    -Name "Kiểm thử ma trận leo thang đặc quyền dọc RBAC ($actorLabel -> ADMIN/MODERATOR)" `
    -Attack "Dùng vai trò $actorLabel thử gọi trực tiếp 6 API đặc quyền: quản lý user, audit log, cấu hình hệ thống, đơn hàng toàn hệ thống, kiểm duyệt và giả lập thanh toán." `
    -Defense "Lớp phân quyền RBAC 2 lớp (Route + Method) chặn tuyệt đối toàn bộ 6 tuyến bằng HTTP 401/403."

$protectedRoutes = @(
    @{ Method = "Get";  Path = "/api/admin/users";               Desc = "Xem toàn bộ tài khoản";       Body = "" },
    @{ Method = "Get";  Path = "/api/admin/audit-logs";          Desc = "Đọc nhật ký kiểm toán";       Body = "" },
    @{ Method = "Put";  Path = "/api/admin/site-config";         Desc = "Sửa cấu hình giao diện";      Body = '{"heroTitle":"Hacked"}' },
    @{ Method = "Get";  Path = "/api/purchases/admin/all-orders"; Desc = "Xem đơn hàng toàn hệ thống"; Body = "" },
    @{ Method = "Get";  Path = "/api/moderator/jobs";            Desc = "Vào khu vực kiểm duyệt";      Body = "" },
    @{ Method = "Post"; Path = "/api/purchases/simulate-payment"; Desc = "Kích hoạt thanh toán giả";   Body = '{"orderCode":"ORD-FAKE","success":true}' }
)

foreach ($route in $protectedRoutes) {
    Show-ProbeLine "$($route.Method.ToUpper()) $($route.Path) ($($route.Desc))"
    $st = Get-StatusCodeForRequest -Method $route.Method -Uri "$BaseUrl$($route.Path)" -Headers $testHeaders -Body $route.Body
    Show-StepResult -Ok ($st -in @(401, 403)) -Detail "HTTP $st | Bị chặn đúng chính sách RBAC." -Passed ([ref]$passed) -Failed ([ref]$failed)
}

Show-DemoSummary -DemoName "DEMO 06 (JWT & RBAC)" -Passed $passed -Failed $failed
if ($failed -gt 0) { exit 1 }
