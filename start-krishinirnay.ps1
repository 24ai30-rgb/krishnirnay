# KrishiNirnay launcher: backend + phone link, kept alive until Ctrl+C.
#  - restarts the backend if it stops answering /health (Windows can kill the
#    listening socket after a Wi-Fi change - WinError 64 - while the process
#    stays alive) or if it crashes
#  - re-applies `adb reverse tcp:8000` to every connected phone/emulator every
#    few seconds, so a replugged device reaches the backend without manual adb
#  - starts Ollama (AI chat) if it isn't running

$Adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
$ServerDir = Join-Path $PSScriptRoot "server"
$HealthUrl = "http://127.0.0.1:8000/health"
$StartupGraceSeconds = 90   # model loading takes a while; don't count failures before this

function Test-Url($url) {
    try { (Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 5).StatusCode -eq 200 } catch { $false }
}

function Start-Backend {
    Write-Host "Starting FastAPI backend..." -ForegroundColor Yellow
    Start-Process -FilePath "python" -ArgumentList "-m", "uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000" `
        -WorkingDirectory $ServerDir -NoNewWindow -PassThru
}

Write-Host "======================================" -ForegroundColor Green
Write-Host "       KRISHINIRNAY STARTING" -ForegroundColor Green
Write-Host "======================================" -ForegroundColor Green

if (-not (Test-Url "http://127.0.0.1:11434/api/version")) {
    Write-Host "Starting Ollama (AI chat)..." -ForegroundColor Yellow
    Start-Process -FilePath "ollama" -ArgumentList "serve" -WindowStyle Hidden
}

$backend = Start-Backend
$startedAt = Get-Date
$failures = 0
$linked = @{}

try {
    while ($true) {
        Start-Sleep -Seconds 5

        if (Test-Path $Adb) {
            $devices = & $Adb devices | Select-String "\tdevice$" | ForEach-Object { ($_.Line -split "\t")[0] }
            foreach ($device in $devices) {
                & $Adb -s $device reverse tcp:8000 tcp:8000 | Out-Null
                if (-not $linked[$device]) { Write-Host "Phone/emulator linked: $device" -ForegroundColor Green; $linked[$device] = $true }
            }
            foreach ($gone in @($linked.Keys | Where-Object { $devices -notcontains $_ })) {
                Write-Host "Phone/emulator unplugged: $gone" -ForegroundColor DarkYellow; $linked.Remove($gone)
            }
        }

        $inGrace = ((Get-Date) - $startedAt).TotalSeconds -lt $StartupGraceSeconds
        if ($backend.HasExited -or (-not $inGrace -and -not (Test-Url $HealthUrl))) { $failures++ } else { $failures = 0 }

        if ($failures -ge 3) {
            Write-Host "Backend not answering - restarting it" -ForegroundColor Red
            if (-not $backend.HasExited) { Stop-Process -Id $backend.Id -Force }
            $backend = Start-Backend
            $startedAt = Get-Date
            $failures = 0
        }
    }
}
finally {
    if ($backend -and -not $backend.HasExited) { Stop-Process -Id $backend.Id -Force }
}
