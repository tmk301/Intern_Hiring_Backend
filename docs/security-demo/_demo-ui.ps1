[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8

function Show-DemoBanner {
    param(
        [string]$Title,
        [string]$Subtitle = "",
        [string]$Target = "",
        [string]$DemoIp = ""
    )
    $line = "=" * 74
    Write-Host ""
    Write-Host $line -ForegroundColor Magenta
    Write-Host "  $Title" -ForegroundColor Magenta
    if ($Subtitle) {
        Write-Host "  $Subtitle" -ForegroundColor DarkMagenta
    }
    if ($Target -or $DemoIp) {
        $meta = @()
        if ($Target) { $meta += "Máy chủ: $Target" }
        if ($DemoIp) { $meta += "IP giả lập: $DemoIp" }
        Write-Host ("  " + ($meta -join "  |  ")) -ForegroundColor Gray
    }
    Write-Host $line -ForegroundColor Magenta
}

function Show-ScenarioBox {
    param(
        [string]$Code,
        [string]$Name,
        [string]$Attack,
        [string]$Defense
    )
    Write-Host ""
    Write-Host "┌─ [$Code] $Name" -ForegroundColor Cyan
    Write-Host "│  Kẻ tấn công làm gì : $Attack" -ForegroundColor Yellow
    Write-Host "│  Hệ thống đối phó   : $Defense" -ForegroundColor DarkCyan
    Write-Host ("└" + ("─" * 73)) -ForegroundColor Cyan
}

function Show-ProbeLine {
    param([string]$Text)
    Write-Host "   ▶ $Text" -ForegroundColor DarkGray
}

function Show-StepResult {
    param(
        [bool]$Ok,
        [string]$Detail,
        [ref]$Passed,
        [ref]$Failed
    )
    if ($Ok) {
        $Passed.Value++
        Write-Host "     [ĐẠT] $Detail" -ForegroundColor Green
    } else {
        $Failed.Value++
        Write-Host "     [LỖI] $Detail" -ForegroundColor Red
    }
}

function Show-DemoSummary {
    param(
        [string]$DemoName,
        [int]$Passed,
        [int]$Failed
    )
    $total = $Passed + $Failed
    $color = if ($Failed -eq 0) { "Green" } else { "Red" }
    Write-Host ""
    Write-Host ("─" * 74) -ForegroundColor DarkGray
    Write-Host "  TỔNG KẾT $DemoName : $Passed/$total ĐẠT | $Failed LỖI" -ForegroundColor $color
    Write-Host ("─" * 74) -ForegroundColor DarkGray
}

function Invoke-SafeGetProbe {
    param(
        [string]$Uri,
        [hashtable]$Headers = @{}
    )
    $status = 0
    $content = ""
    $server = ""
    $cfRay = ""
    $contentType = ""
    $pageSize = ""

    if ($PSVersionTable.PSVersion.Major -ge 7) {
        $resp = Invoke-WebRequest -Uri $Uri -Method Get -Headers $Headers -TimeoutSec 20 -SkipHttpErrorCheck
        $status = [int]$resp.StatusCode
        $content = [string]$resp.Content
        $server = ($resp.Headers["Server"] -join "")
        $cfRay = ($resp.Headers["CF-RAY"] -join "")
        $contentType = ($resp.Headers["Content-Type"] -join "")
        $pageSize = ($resp.Headers["X-Page-Size"] -join "")
    } else {
        try {
            $resp = Invoke-WebRequest -Uri $Uri -Method Get -Headers $Headers -TimeoutSec 20 -UseBasicParsing
            $status = [int]$resp.StatusCode
            $content = [string]$resp.Content
            $server = ($resp.Headers["Server"] -join "")
            $cfRay = ($resp.Headers["CF-RAY"] -join "")
            $contentType = ($resp.Headers["Content-Type"] -join "")
            $pageSize = ($resp.Headers["X-Page-Size"] -join "")
        } catch {
            $r = $_.Exception.Response
            if ($r) {
                $status = [int]$r.StatusCode
                try { $server = [string]$r.Headers["Server"] } catch {}
                try { $cfRay = [string]$r.Headers["CF-RAY"] } catch {}
                try { $contentType = [string]$r.Headers["Content-Type"] } catch {}
            }
        }
    }

    $isEdgeWaf = ($status -eq 403) -and ($server -match "cloudflare" -or [bool]$cfRay) -and ($contentType -like "*text/html*")
    return @{
        Status      = $status
        Content     = $content
        Server      = $server
        CfRay       = $cfRay
        ContentType = $contentType
        PageSize    = $pageSize
        IsEdgeWaf   = $isEdgeWaf
    }
}
