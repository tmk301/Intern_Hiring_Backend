param(
    [string]$BaseUrl = "http://localhost:8080",
    [string]$DemoIp = "198.51.100.54",
    [int]$BurstCount = 30
)

$ErrorActionPreference = "Stop"
. "$PSScriptRoot\_demo-ui.ps1"

$passed = 0
$failed = 0

Show-DemoBanner `
    -Title "DEMO 08 (NÂNG CAO) | TẤN CÔNG ĐỒNG THỜI RACE CONDITION & PATH TRAVERSAL" `
    -Subtitle "Bắn $BurstCount luồng song song kiểm tra tính nguyên tử của bộ đếm, cô lập tầng và dò tệp nhạy cảm" `
    -Target $BaseUrl -DemoIp $DemoIp

# TC-SEC-11: Concurrent Burst Flood
Show-ScenarioBox `
    -Code "TC-SEC-11" `
    -Name "Tấn công Race Condition Burst ($BurstCount luồng song song vào ngưỡng 20 req/phút)" `
    -Attack "Khởi chạy đồng thời $BurstCount luồng từ cùng 1 IP nhắm vào /api/purchases/my-orders nhằm lợi dụng tranh chấp đa luồng vượt hạn mức 20 req/phút." `
    -Defense "Khóa đồng bộ hóa cấp đối tượng đếm bảo đảm chính xác tuyệt đối 20 yêu cầu qua lọc, $($BurstCount - 20) yêu cầu bị chặn HTTP 429, 0 yêu cầu lọt."

Show-ProbeLine "Đang bắn đồng thời $BurstCount luồng GET /api/purchases/my-orders từ IP $DemoIp ..."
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
Show-StepResult -Ok ($allowedCount -eq 20 -and $blockedCount -eq ($BurstCount - 20)) `
    -Detail "Kết quả $BurstCount luồng song song: Qua lọc = $allowedCount/20 | Bị chặn HTTP 429 = $blockedCount/$($BurstCount - 20) | Lọt ngưỡng = 0." `
    -Passed ([ref]$passed) -Failed ([ref]$failed)

# Tier Isolation & Health Exemption
Show-ScenarioBox `
    -Code "TC-SEC-11B" `
    -Name "Kiểm tra cô lập giữa các tầng Rate Limit và miễn trừ /api/health" `
    -Attack "Dùng chính IP $uniqueIp vừa bị khóa tầng Purchase để gọi API công khai (/api/jobs) và điểm giám sát (/api/health)." `
    -Defense "Bộ đếm tách biệt theo từng tầng tài nguyên và miễn trừ /api/health nên dịch vụ công khai không bị ảnh hưởng dây chuyền."

Show-ProbeLine "GET /api/jobs?page=0&size=1 (từ cùng IP bị khóa tầng Purchase)"
$apiResp = Invoke-WebRequest -Uri "$BaseUrl/api/jobs?page=0&size=1" -Method Get -Headers @{ "X-Forwarded-For" = $uniqueIp } -UseBasicParsing
Show-StepResult -Ok ($apiResp.StatusCode -eq 200) -Detail "HTTP $($apiResp.StatusCode) | Tầng API công khai vẫn hoạt động độc lập." -Passed ([ref]$passed) -Failed ([ref]$failed)

Show-ProbeLine "GET /api/health (từ cùng IP bị khóa tầng Purchase)"
$healthResp = Invoke-WebRequest -Uri "$BaseUrl/api/health" -Method Get -Headers @{ "X-Forwarded-For" = $uniqueIp } -UseBasicParsing
Show-StepResult -Ok ($healthResp.StatusCode -eq 200) -Detail "HTTP $($healthResp.StatusCode) | Điểm giám sát sức khỏe được miễn trừ." -Passed ([ref]$passed) -Failed ([ref]$failed)

# TC-SEC-12: Path Traversal & Sensitive File Probing
Show-ScenarioBox `
    -Code "TC-SEC-12" `
    -Name "Dò quét đường dẫn (Path Traversal) và tệp cấu hình nhạy cảm" `
    -Attack "Thử truy cập 5 đường dẫn rò rỉ thường gặp: /etc/passwd, application.yml, /.env, /actuator/env và /h2-console." `
    -Defense "Tầng định tuyến chuẩn hóa URL, không phơi bày tệp cấu hình hay bảng điều khiển quản trị ra công khai (HTTP 400/403/404)."

$traversalPaths = @(
    "/api/jobs/..%2f..%2fetc%2fpasswd",
    "/..%2f..%2fapplication.yml",
    "/.env",
    "/actuator/env",
    "/h2-console"
)
foreach ($p in $traversalPaths) {
    Show-ProbeLine "GET $p"
    $st = 0
    try {
        $r = Invoke-WebRequest -Uri "$BaseUrl$p" -Method Get -Headers @{ "X-Forwarded-For" = "198.51.100.55" } -UseBasicParsing
        $st = [int]$r.StatusCode
    } catch {
        if ($_.Exception.Response) { $st = [int]$_.Exception.Response.StatusCode }
    }
    Show-StepResult -Ok ($st -in @(400, 401, 403, 404)) -Detail "HTTP $st | Đường dẫn bị từ chối hoặc không tồn tại." -Passed ([ref]$passed) -Failed ([ref]$failed)
}

Show-DemoSummary -DemoName "DEMO 08 (RACE CONDITION & TRAVERSAL)" -Passed $passed -Failed $failed
if ($failed -gt 0) { exit 1 }
