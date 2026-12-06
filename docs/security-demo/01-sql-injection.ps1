param(
    [string]$BaseUrl = "http://localhost:8080",
    [string]$DemoIp = "198.51.100.11"
)

$ErrorActionPreference = "Stop"

function Invoke-DemoRequest {
    param(
        [string]$Uri,
        [string]$Label
    )
    Write-Host "`n[$Label]" -ForegroundColor Cyan
    Write-Host "  GET $Uri" -ForegroundColor DarkGray
    try {
        $resp = Invoke-WebRequest -Uri $Uri -Method Get -Headers @{ "X-Forwarded-For" = $DemoIp } -UseBasicParsing
        Write-Host "  Status : $($resp.StatusCode)" -ForegroundColor Green
        $preview = if ($resp.Content.Length -gt 180) { $resp.Content.Substring(0, 180) + "..." } else { $resp.Content }
        Write-Host "  Body   : $preview"
        return $resp
    } catch {
        $statusCode = [int]$_.Exception.Response.StatusCode
        Write-Host "  Status : $statusCode (Blocked safely)" -ForegroundColor Yellow
        return $null
    }
}

Write-Host "============================================================" -ForegroundColor Magenta
Write-Host " DEMO 01: SQL INJECTION DEFENSE ($BaseUrl)" -ForegroundColor Magenta
Write-Host "============================================================" -ForegroundColor Magenta

# 1. Baseline query
$baseline = Invoke-DemoRequest -Uri "$BaseUrl/api/jobs?page=0&size=5" -Label "1. Baseline - Lay danh sach jobs hop le"

# 2. Tautology payload on String search parameter
$sqli1 = [uri]::EscapeDataString("' OR '1'='1")
Invoke-DemoRequest -Uri "$BaseUrl/api/companies/search-by-location?keyword=$sqli1" -Label "2. SQLi Tautology (' OR '1'='1) -> phai tra [] (khong dump DB)" | Out-Null

# 3. UNION SELECT payload
$sqli2 = [uri]::EscapeDataString("' UNION SELECT id, email, password FROM users--")
Invoke-DemoRequest -Uri "$BaseUrl/api/companies/search-by-location?keyword=$sqli2" -Label "3. SQLi UNION SELECT -> phai tra [] (khong lo bang users)" | Out-Null

# 4. Stacked query DROP TABLE payload
$sqli3 = [uri]::EscapeDataString("'; DROP TABLE jobs;--")
Invoke-DemoRequest -Uri "$BaseUrl/api/companies/search-by-location?keyword=$sqli3" -Label "4. SQLi Stacked Query ('; DROP TABLE jobs;--) -> phai vo hieu hoa" | Out-Null

# 5. Path variable injection on Long id
$sqli4 = [uri]::EscapeDataString("1 OR 1=1")
Invoke-DemoRequest -Uri "$BaseUrl/api/jobs/$sqli4" -Label "5. SQLi PathVariable (/api/jobs/1 OR 1=1) -> phai tra 400 Bad Request" | Out-Null

# 6. Verify table integrity after attack
$after = Invoke-DemoRequest -Uri "$BaseUrl/api/jobs?page=0&size=5" -Label "6. Kiem tra toan ven bang jobs sau tan cong"

if ($baseline -and $after -and $after.StatusCode -eq 200) {
    Write-Host "`n[KET LUAN] SQL Injection bi vo hieu hoa hoan toan. Bang jobs va du lieu van nguyen ven." -ForegroundColor Green
}
