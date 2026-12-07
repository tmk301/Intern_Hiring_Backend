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
