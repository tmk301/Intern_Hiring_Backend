param(
    [string]$FrontendUrl = "https://intern-hiring-prod.vercel.app",
    [string]$BackendUrl = "",
    [string]$CandidateToken = ""
)

$ErrorActionPreference = "Stop"
if ($CandidateToken) { $CandidateToken = ($CandidateToken.Trim() -replace '^(?i)Bearer\s+', '') }
$FrontendUrl = $FrontendUrl.TrimEnd('/')
if ($BackendUrl) { $BackendUrl = $BackendUrl.TrimEnd('/') }

. "$PSScriptRoot\_demo-ui.ps1"

$passed = 0
$failed = 0

function Get-HeaderValue {
    param($Headers, [string]$Name)
    if ($null -eq $Headers) { return "" }
    try {
        $values = $null
        if ($Headers.PSObject.Methods.Name -contains "TryGetValues") {
            if ($Headers.TryGetValues($Name, [ref]$values)) { return ($values -join ", ") }
            return ""
        }
        $val = $Headers[$Name]
        if ($val -is [System.Array]) { return ($val -join ", ") }
        return [string]$val
    } catch {
        return ""
    }
}

function Test-TlsHandshake {
    param([string]$Url)
    $uri = [System.Uri]$Url
    $hostName = $uri.Host
    $port = if ($uri.Port -gt 0) { $uri.Port } else { 443 }
    $tcp = $null
    $ssl = $null
    try {
        $tcp = New-Object System.Net.Sockets.TcpClient
        $tcp.Connect($hostName, $port)
        $ssl = New-Object System.Net.Security.SslStream($tcp.GetStream(), $false)
        $ssl.AuthenticateAsClient($hostName)
        $cert = New-Object System.Security.Cryptography.X509Certificates.X509Certificate2($ssl.RemoteCertificate)
        return @{
            Ok       = $true
            Protocol = $ssl.SslProtocol.ToString()
            Subject  = $cert.Subject
            Issuer   = $cert.Issuer
            NotAfter = $cert.NotAfter.ToString("yyyy-MM-dd")
        }
    } catch {
        return @{ Ok = $false; Error = $_.Exception.Message }
    } finally {
        if ($ssl) { $ssl.Dispose() }
        if ($tcp) { $tcp.Dispose() }
    }
}

function Get-StatusOnly {
    param([string]$Method, [string]$Uri, [hashtable]$Headers = @{}, [string]$Body = "")
    try {
        if ($Body) {
            $r = Invoke-WebRequest -Uri $Uri -Method $Method -Headers $Headers -ContentType "application/json" -Body $Body -UseBasicParsing
        } else {
            $r = Invoke-WebRequest -Uri $Uri -Method $Method -Headers $Headers -UseBasicParsing
        }
        return @{ Status = [int]$r.StatusCode; Headers = $r.Headers; Content = $r.Content }
    } catch {
        $resp = $_.Exception.Response
        if ($resp) {
            return @{ Status = [int]$resp.StatusCode; Headers = $resp.Headers; Content = "" }
        }
        throw
    }
}

Show-DemoBanner `
    -Title "DEMO 09 (PRODUCTION) | KIỂM CHỨNG CẤU HÌNH BẢO MẬT TRÊN DOMAIN THẬT" `
    -Subtitle "Kiểm tra an toàn (chỉ đọc/không gây tải): HTTPS/TLS, 6 Security Headers, CORS & RBAC" `
    -Target $FrontendUrl

# 1. TLS / HTTPS Redirect & Handshake on Frontend (Vercel)
Show-ScenarioBox `
    -Code "PROD-TLS" `
    -Name "Kiểm chứng mã hóa đường truyền HTTPS/TLS & ép chuyển hướng HTTP -> HTTPS (Mục 5.1.1)" `
    -Attack "Thử truy cập bằng giao thức không mã hóa HTTP và kiểm tra phiên bản TLS + chứng chỉ số trên tên miền thật." `
    -Defense "Mọi truy cập HTTP tự chuyển hướng sang HTTPS (301/308); kết nối sử dụng TLS 1.2/1.3 với chứng chỉ hợp lệ."

$feUri = [System.Uri]$FrontendUrl
$httpUrl = "http://$($feUri.Host)/"
Show-ProbeLine "Kiểm tra chuyển hướng HTTP -> HTTPS: GET $httpUrl"
try {
    $httpResp = Invoke-WebRequest -Uri $httpUrl -Method Get -MaximumRedirection 0 -ErrorAction SilentlyContinue -UseBasicParsing
    $redirStatus = [int]$httpResp.StatusCode
    $loc = Get-HeaderValue -Headers $httpResp.Headers -Name "Location"
    Show-StepResult -Ok ($redirStatus -in @(301, 302, 307, 308) -and $loc -like "https://*") `
        -Detail "HTTP $redirStatus -> Location: $loc" -Passed ([ref]$passed) -Failed ([ref]$failed)
} catch {
    $resp = $_.Exception.Response
    $redirStatus = if ($resp) { [int]$resp.StatusCode } else { 0 }
    $loc = if ($resp) { Get-HeaderValue -Headers $resp.Headers -Name "Location" } else { "" }
    Show-StepResult -Ok ($redirStatus -in @(301, 302, 307, 308) -and $loc -like "https://*") `
        -Detail "HTTP $redirStatus -> Location: $loc" -Passed ([ref]$passed) -Failed ([ref]$failed)
}

Show-ProbeLine "Kiểm tra bắt tay TLS (SslStream) tới $($feUri.Host):443"
$tlsFe = Test-TlsHandshake -Url $FrontendUrl
if ($tlsFe.Ok) {
    $isModernTls = $tlsFe.Protocol -match "Tls13|Tls12"
    Show-StepResult -Ok $isModernTls `
        -Detail "Giao thức: $($tlsFe.Protocol) | Chứng chỉ hết hạn: $($tlsFe.NotAfter) | Issuer: $($tlsFe.Issuer)" `
        -Passed ([ref]$passed) -Failed ([ref]$failed)
} else {
    Show-StepResult -Ok $false -Detail "Lỗi bắt tay TLS: $($tlsFe.Error)" -Passed ([ref]$passed) -Failed ([ref]$failed)
}

# 2. Frontend 6 HTTP Security Headers (vercel.json)
Show-ScenarioBox `
    -Code "PROD-HDR-FE" `
    -Name "Kiểm tra đủ 6 HTTP Security Headers trên Frontend Production (Bảng 5.1)" `
    -Attack "Kiểm tra phản hồi thực tế của $FrontendUrl xem cấu hình vercel.json đã được Vercel áp dụng đầy đủ chưa." `
    -Defense "Phải có đủ HSTS (preload), CSP (frame-ancestors 'none'), nosniff, X-Frame-Options: DENY, Referrer-Policy và Permissions-Policy."

Show-ProbeLine "GET $FrontendUrl/"
$feResp = Invoke-WebRequest -Uri "$FrontendUrl/" -Method Get -UseBasicParsing
$feChecks = @(
    @{ Name = "Strict-Transport-Security"; Pattern = "max-age=31536000" },
    @{ Name = "Content-Security-Policy";   Pattern = "frame-ancestors 'none'" },
    @{ Name = "X-Content-Type-Options";    Pattern = "nosniff" },
    @{ Name = "X-Frame-Options";           Pattern = "DENY" },
    @{ Name = "Referrer-Policy";           Pattern = "strict-origin-when-cross-origin" },
    @{ Name = "Permissions-Policy";        Pattern = "camera=\(\)" }
)
foreach ($chk in $feChecks) {
    $val = Get-HeaderValue -Headers $feResp.Headers -Name $chk.Name
    $ok = [bool]($val -and ($val -match $chk.Pattern))
    $preview = if ($val.Length -gt 85) { $val.Substring(0, 85) + "..." } else { $val }
    Show-StepResult -Ok $ok -Detail ("{0,-26}: {1}" -f $chk.Name, $(if ($val) { $preview } else { "(THIẾU)" })) `
        -Passed ([ref]$passed) -Failed ([ref]$failed)
}

# 3. SPA routes availability on Vercel
Show-ScenarioBox `
    -Code "PROD-SPA" `
    -Name "Kiểm tra tuyến giao diện chính (/jobs, /purchase) & SPA Rewrite trên Vercel" `
    -Attack "Truy cập trực tiếp các đường dẫn SPA có tham số tìm kiếm để xác nhận không lỗi 404 và vẫn giữ nguyên Security Headers." `
    -Defense "Trả HTTP 200 (text/html) kèm CSP và X-Frame-Options: DENY."

foreach ($spaPath in @("/jobs", "/purchase")) {
    Show-ProbeLine "GET $FrontendUrl$spaPath"
    $rSpa = Get-StatusOnly -Method "Get" -Uri "$FrontendUrl$spaPath"
    $xfo = Get-HeaderValue -Headers $rSpa.Headers -Name "X-Frame-Options"
    Show-StepResult -Ok ($rSpa.Status -eq 200 -and $xfo -eq "DENY") `
        -Detail "HTTP $($rSpa.Status) | X-Frame-Options: $xfo" -Passed ([ref]$passed) -Failed ([ref]$failed)
}

# 4. Backend Production Checks (if -BackendUrl supplied)
if ($BackendUrl) {
    Show-ScenarioBox `
        -Code "PROD-BE-TLS" `
        -Name "Kiểm tra kết nối HTTPS/TLS, /api/health & 6 Security Headers trên Backend Production" `
        -Attack "Kiểm chứng tầng API triển khai thực tế ($BackendUrl) về mã hóa vận chuyển, trạng thái sẵn sàng và bộ tiêu đề bảo mật." `
        -Defense "TLS 1.2/1.3 hợp lệ, /api/health trả HTTP 200 và API gắn đủ bộ tiêu đề OWASP Secure Headers."

    if ($BackendUrl -like "https://*") {
        Show-ProbeLine "Bắt tay TLS tới $BackendUrl"
        $tlsBe = Test-TlsHandshake -Url $BackendUrl
        Show-StepResult -Ok ($tlsBe.Ok -and $tlsBe.Protocol -match "Tls13|Tls12") `
            -Detail $(if ($tlsBe.Ok) { "Giao thức: $($tlsBe.Protocol) | Chứng chỉ hết hạn: $($tlsBe.NotAfter)" } else { "Lỗi TLS: $($tlsBe.Error)" }) `
            -Passed ([ref]$passed) -Failed ([ref]$failed)
    }

    Show-ProbeLine "GET $BackendUrl/api/health"
    $beHealth = Get-StatusOnly -Method "Get" -Uri "$BackendUrl/api/health"
    Show-StepResult -Ok ($beHealth.Status -eq 200) `
        -Detail "HTTP $($beHealth.Status) | Body: $($beHealth.Content)" -Passed ([ref]$passed) -Failed ([ref]$failed)

    Show-ProbeLine "GET $BackendUrl/api/jobs?page=0&size=500 (kiểm tra Headers + kẹp biên phân trang)"
    $beJobs = Get-StatusOnly -Method "Get" -Uri "$BackendUrl/api/jobs?page=0&size=500"
    $pageSize = Get-HeaderValue -Headers $beJobs.Headers -Name "X-Page-Size"
    $pageSizeValid = ($pageSize -match '^\d+$' -and [int]$pageSize -le 100)
    Show-StepResult -Ok ($beJobs.Status -eq 200 -and $pageSizeValid) `
        -Detail "HTTP $($beJobs.Status) | X-Page-Size=$(if ($pageSize) { $pageSize } else { '(THIẾU)' }) (kỳ vọng <= 100)" `
        -Passed ([ref]$passed) -Failed ([ref]$failed)

    foreach ($hName in @("Content-Security-Policy", "X-Content-Type-Options", "X-Frame-Options", "Referrer-Policy", "Permissions-Policy")) {
        $v = Get-HeaderValue -Headers $beJobs.Headers -Name $hName
        Show-StepResult -Ok ([bool]$v) -Detail ("BE {0,-24}: {1}" -f $hName, $(if ($v) { $v } else { "(THIẾU)" })) `
            -Passed ([ref]$passed) -Failed ([ref]$failed)
    }

    Show-ScenarioBox `
        -Code "PROD-CORS-RBAC" `
        -Name "Kiểm tra CORS Whitelist, RBAC & khóa thanh toán giả lập trên Backend Production" `
        -Attack "Gửi tiền kiểm CORS từ tên miền hợp lệ ($FrontendUrl) so với tên miền lạ; kiểm tra chặn truy cập trái phép không token và simulate-payment." `
        -Defense "Cho phép đúng $FrontendUrl, từ chối nguồn lạ; chặn /api/admin/users và /api/purchases/simulate-payment bằng HTTP 401/403."

    Show-ProbeLine "OPTIONS /api/purchases/checkout (Origin hợp lệ: $FrontendUrl)"
    $corsOk = Get-StatusOnly -Method "Options" -Uri "$BackendUrl/api/purchases/checkout" -Headers @{
        "Origin" = $FrontendUrl
        "Access-Control-Request-Method" = "POST"
        "Access-Control-Request-Headers" = "Authorization, Content-Type"
    }
    $acaoOk = Get-HeaderValue -Headers $corsOk.Headers -Name "Access-Control-Allow-Origin"
    Show-StepResult -Ok ($acaoOk -eq $FrontendUrl) `
        -Detail "HTTP $($corsOk.Status) | Access-Control-Allow-Origin: $acaoOk (đúng whitelist Production)" `
        -Passed ([ref]$passed) -Failed ([ref]$failed)

    $evilOrigin = "https://untrusted-origin.example"
    Show-ProbeLine "OPTIONS /api/purchases/checkout (Origin lạ: $evilOrigin)"
    $corsBad = Get-StatusOnly -Method "Options" -Uri "$BackendUrl/api/purchases/checkout" -Headers @{
        "Origin" = $evilOrigin
        "Access-Control-Request-Method" = "POST"
    }
    $acaoBad = Get-HeaderValue -Headers $corsBad.Headers -Name "Access-Control-Allow-Origin"
    Show-StepResult -Ok ($acaoBad -ne $evilOrigin -and $acaoBad -ne "*") `
        -Detail "HTTP $($corsBad.Status) | Không cấp Access-Control-Allow-Origin cho tên miền lạ." `
        -Passed ([ref]$passed) -Failed ([ref]$failed)

    Show-ProbeLine "GET /api/admin/users (không token -> kỳ vọng 401/403)"
    $adminUnauth = Get-StatusOnly -Method "Get" -Uri "$BackendUrl/api/admin/users"
    Show-StepResult -Ok ($adminUnauth.Status -in @(401, 403)) `
        -Detail "HTTP $($adminUnauth.Status) | Chặn truy cập trái phép vào quản trị." -Passed ([ref]$passed) -Failed ([ref]$failed)

    Show-ProbeLine "POST /api/purchases/simulate-payment (kỳ vọng bị khóa 401/403)"
    $simHeaders = @{}
    if ($CandidateToken) { $simHeaders["Authorization"] = "Bearer $CandidateToken" }
    $simResp = Get-StatusOnly -Method "Post" -Uri "$BackendUrl/api/purchases/simulate-payment" -Headers $simHeaders -Body '{"orderCode":"ORD-CHECK","success":true}'
    Show-StepResult -Ok ($simResp.Status -in @(401, 403)) `
        -Detail "HTTP $($simResp.Status) | Chức năng thanh toán giả lập đã khóa trên Production." -Passed ([ref]$passed) -Failed ([ref]$failed)

    if ($CandidateToken) {
        Show-ProbeLine "GET /api/auth/me & GET /api/admin/users với tài khoản CANDIDATE thật"
        $meResp = Get-StatusOnly -Method "Get" -Uri "$BackendUrl/api/auth/me" -Headers @{ "Authorization" = "Bearer $CandidateToken" }
        $admCand = Get-StatusOnly -Method "Get" -Uri "$BackendUrl/api/admin/users" -Headers @{ "Authorization" = "Bearer $CandidateToken" }
        Show-StepResult -Ok ($meResp.Status -eq 200 -and $admCand.Status -eq 403) `
            -Detail "/api/auth/me = HTTP $($meResp.Status) | CANDIDATE -> /api/admin/users = HTTP $($admCand.Status) Forbidden" `
            -Passed ([ref]$passed) -Failed ([ref]$failed)
    }
} else {
    Write-Host ""
    Write-Host "  (Chưa truyền -BackendUrl nên mới kiểm chứng Frontend Vercel; truyền thêm -BackendUrl `"https://<backend-cua-ban>.onrender.com`" để kiểm chứng luôn tầng API.)" -ForegroundColor Yellow
}

Show-DemoSummary -DemoName "DEMO 09 (PRODUCTION SECURITY POSTURE)" -Passed $passed -Failed $failed
if ($failed -gt 0) { exit 1 }
