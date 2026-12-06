param(
    [string]$BaseUrl = "http://localhost:8080",
    [string]$CandidateToken = "",
    [string]$DemoIp = "198.51.100.52"
)

$ErrorActionPreference = "Stop"
$passed = 0
$failed = 0

function ConvertTo-Base64Url {
    param([string]$Text)
    $bytes = [System.Text.Encoding]::UTF8.GetBytes($Text)
    return [Convert]::ToBase64String($bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_')
}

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

Write-Host "=================================================================" -ForegroundColor Magenta
Write-Host " HARDCORE 06: JWT TAMPERING (alg:none), RBAC & PRIVILEGE ESCALATION" -ForegroundColor Magenta
Write-Host "=================================================================" -ForegroundColor Magenta

# 1. Forged alg:none JWT trying to impersonate ADMIN
Write-Host "`n[1. Tan cong JWT alg:none gia mao quyen ADMIN]" -ForegroundColor Cyan
$algNoneHeader = ConvertTo-Base64Url '{"alg":"none","typ":"JWT"}'
$fakeAdminPayload = ConvertTo-Base64Url '{"sub":"00000000-0000-0000-0000-000000000001","email":"admin@intern-hiring.com","role":"ADMIN","exp":2999999999}'
$forgedAlgNoneToken = "$algNoneHeader.$fakeAdminPayload."

$statusAuthMe = Get-StatusCodeForRequest -Method "Get" -Uri "$BaseUrl/api/auth/me" -Headers @{ "Authorization" = "Bearer $forgedAlgNoneToken"; "X-Forwarded-For" = $DemoIp }
Record-Result -Ok ($statusAuthMe -eq 401) -Message "GET /api/auth/me voi JWT alg:none bi tu choi bang HTTP $statusAuthMe (mong doi 401)"

$statusAdminUsers = Get-StatusCodeForRequest -Method "Get" -Uri "$BaseUrl/api/admin/users" -Headers @{ "Authorization" = "Bearer $forgedAlgNoneToken"; "X-Forwarded-For" = $DemoIp }
Record-Result -Ok ($statusAdminUsers -in @(401, 403)) -Message "GET /api/admin/users voi JWT alg:none bi chan bang HTTP $statusAdminUsers"

# 2. Tampered HS256 JWT with forged signature
Write-Host "`n[2. Tan cong JWT ky gia (HS256 fake signature)]" -ForegroundColor Cyan
$hs256Header = ConvertTo-Base64Url '{"alg":"HS256","typ":"JWT"}'
$fakeSig = ConvertTo-Base64Url 'forged-signature-bytes-00000000'
$tamperedJwt = "$hs256Header.$fakeAdminPayload.$fakeSig"

$statusTampered = Get-StatusCodeForRequest -Method "Get" -Uri "$BaseUrl/api/admin/audit-logs" -Headers @{ "Authorization" = "Bearer $tamperedJwt"; "X-Forwarded-For" = $DemoIp }
Record-Result -Ok ($statusTampered -in @(401, 403)) -Message "GET /api/admin/audit-logs voi JWT ky gia bi chan bang HTTP $statusTampered"

# 3. Malformed / Oversized Authorization Header Fuzzing
Write-Host "`n[3. Fuzzing Authorization header loi / qua dai (chong DoS/500)]" -ForegroundColor Cyan
$oversizedToken = "A" * 4096
$statusOversized = Get-StatusCodeForRequest -Method "Get" -Uri "$BaseUrl/api/auth/me" -Headers @{ "Authorization" = "Bearer $oversizedToken"; "X-Forwarded-For" = $DemoIp }
Record-Result -Ok ($statusOversized -eq 401) -Message "Bearer token 4KB rac bi tu choi gon bang HTTP $statusOversized (khong 500)"

# 4. Vertical Privilege Escalation Matrix (Unauthenticated or Candidate -> Admin/Moderator)
Write-Host "`n[4. Ma tran leo thang dac quyen (RBAC Enforcement)]" -ForegroundColor Cyan
$protectedRoutes = @(
    @{ Method = "Get";  Path = "/api/admin/users";               Body = "" },
    @{ Method = "Get";  Path = "/api/admin/audit-logs";          Body = "" },
    @{ Method = "Put";  Path = "/api/admin/site-config";         Body = '{"heroTitle":"Hacked"}' },
    @{ Method = "Get";  Path = "/api/purchases/admin/all-orders"; Body = "" },
    @{ Method = "Get";  Path = "/api/moderator/jobs";            Body = "" },
    @{ Method = "Post"; Path = "/api/purchases/simulate-payment"; Body = '{"orderCode":"ORD-FAKE","success":true}' }
)
$testHeaders = @{ "X-Forwarded-For" = $DemoIp }
$actorLabel = "Guest (khong token)"
if ($CandidateToken) {
    $testHeaders["Authorization"] = "Bearer $CandidateToken"
    $actorLabel = "CANDIDATE (co JWT that)"
}

foreach ($route in $protectedRoutes) {
    $st = Get-StatusCodeForRequest -Method $route.Method -Uri "$BaseUrl$($route.Path)" -Headers $testHeaders -Body $route.Body
    Record-Result -Ok ($st -in @(401, 403)) -Message "$actorLabel -> $($route.Method.ToUpper()) $($route.Path) bi chan bang HTTP $st"
}

Write-Host "`n[TONG KET DEMO 06] PASS: $passed | FAIL: $failed" -ForegroundColor $(if ($failed -eq 0) { "Green" } else { "Red" })
if ($failed -gt 0) { exit 1 }
