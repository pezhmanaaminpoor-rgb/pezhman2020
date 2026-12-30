<#
.SYNOPSIS
    ONYX Enterprise Accounting & Jewelry Management — Automated Windows Setup & Server Manager
    Client: ONYX - OMID GOLD & JEWELRY
    Architect & Developer: Pezhman Aminpour
    Version: 1.0.0
#>
param(
    [ValidateSet("menu", "auto", "start", "full", "backup", "diag", "update", "card")]
    [string]$Action = "auto",
    [int]$Port = 8000,
    [switch]$NoPause
)

$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
try { [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12 } catch {}

# ── Constants ─────────────────────────────────────────────────────────────────
$REPO_URL       = "https://github.com/pezhmanaaminpoor-rgb/pezhman2020.git"
$ZIP_URL        = "https://github.com/pezhmanaaminpoor-rgb/pezhman2020/archive/refs/heads/main.zip"
$DEFAULT_ROOT   = Join-Path $env:USERPROFILE "ONYX_Server\pezhman2020"
$BACKUP_ROOT    = Join-Path $env:USERPROFILE "ONYX_Backups"
$FW_RULE_API    = "ONYX API Server Port"
$FW_RULE_WEB    = "ONYX Web Panel Ports"

# ── UI Helpers ────────────────────────────────────────────────────────────────
function Write-Banner {
    Clear-Host
    Write-Host "=================================================================" -ForegroundColor DarkYellow
    Write-Host "        ONYX  -  OMID GOLD & JEWELRY  |  AUTO INSTALLER          " -ForegroundColor Yellow
    Write-Host "        Enterprise Accounting, Inventory & Anti-Fraud API        " -ForegroundColor Gray
    Write-Host "        Designed & Developed by Pezhman Aminpour                 " -ForegroundColor DarkGray
    Write-Host "=================================================================" -ForegroundColor DarkYellow
    Write-Host ""
}

function Step-Log([string]$msg) { Write-Host "[*] $msg" -ForegroundColor Cyan }
function Ok-Log([string]$msg)   { Write-Host "[OK] $msg" -ForegroundColor Green }
function Warn-Log([string]$msg) { Write-Host "[!] $msg" -ForegroundColor Yellow }
function Err-Log([string]$msg)  { Write-Host "[X] $msg" -ForegroundColor Red }

function Test-IsAdmin {
    try {
        $id = [Security.Principal.WindowsIdentity]::GetCurrent()
        $pr = New-Object Security.Principal.WindowsPrincipal($id)
        return $pr.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
    } catch { return $false }
}

function Get-ProjectRoot {
    # 1. If script lives inside <repo>\scripts\ONYX_Manager.ps1
    if ($PSScriptRoot) {
        $candidate = Split-Path -Parent $PSScriptRoot
        if (Test-Path (Join-Path $candidate "backend\app\main.py")) { return $candidate }
    }
    # 2. Current working directory
    $cwd = (Get-Location).Path
    if (Test-Path (Join-Path $cwd "backend\app\main.py")) { return $cwd }
    if (Test-Path (Join-Path $cwd "pezhman2020\backend\app\main.py")) { return (Join-Path $cwd "pezhman2020") }
    # 3. Default install location
    return $DEFAULT_ROOT
}

function Ensure-AdminForFirewall([int]$TargetPort) {
    $ruleName = "$FW_RULE_API $TargetPort"
    $existing = $null
    try { $existing = Get-NetFirewallRule -DisplayName $ruleName -ErrorAction SilentlyContinue } catch {}
    if ($existing) {
        Ok-Log "Firewall rule '$ruleName' already configured."
        return $true
    }
    if (-not (Test-IsAdmin)) {
        Warn-Log "Administrator permission is required to open port $TargetPort in Windows Firewall."
        $ans = Read-Host "Open UAC prompt to configure firewall automatically now? (Y/N)"
        if ($ans -match "^[Yy]") {
            try {
                $cmd = "New-NetFirewallRule -DisplayName '$ruleName' -Direction Inbound -Protocol TCP -LocalPort $TargetPort -Action Allow -Profile Any -ErrorAction Stop | Out-Null; " +
                       "New-NetFirewallRule -DisplayName '$FW_RULE_WEB' -Direction Inbound -Protocol TCP -LocalPort 5173,8080 -Action Allow -Profile Any -ErrorAction SilentlyContinue | Out-Null"
                Start-Process powershell.exe -Verb RunAs -Wait -ArgumentList "-NoProfile -ExecutionPolicy Bypass -Command `"$cmd`""
                Ok-Log "Firewall configured successfully for port $TargetPort (and web ports 5173/8080)."
                return $true
            } catch {
                Warn-Log "Could not auto-configure firewall: $($_.Exception.Message)"
                return $false
            }
        }
        return $false
    }
    try {
        New-NetFirewallRule -DisplayName $ruleName -Direction Inbound -Protocol TCP -LocalPort $TargetPort -Action Allow -Profile Any | Out-Null
        if (-not (Get-NetFirewallRule -DisplayName $FW_RULE_WEB -ErrorAction SilentlyContinue)) {
            New-NetFirewallRule -DisplayName $FW_RULE_WEB -Direction Inbound -Protocol TCP -LocalPort 5173,8080 -Action Allow -Profile Any -ErrorAction SilentlyContinue | Out-Null
        }
        Ok-Log "Windows Firewall opened for TCP port $TargetPort (and web ports 5173/8080)."
        return $true
    } catch {
        Warn-Log "Firewall rule creation warning: $($_.Exception.Message)"
        return $false
    }
}

function Find-Python {
    $candidates = @(
        @{ cmd = "python"; args = @() },
        @{ cmd = "py";     args = @("-3.15") },
        @{ cmd = "py";     args = @("-3.13") },
        @{ cmd = "py";     args = @("-3.12") },
        @{ cmd = "py";     args = @("-3") }
    )
    foreach ($c in $candidates) {
        if (Get-Command $c.cmd -ErrorAction SilentlyContinue) {
            try {
                $ver = & $c.cmd @($c.args + @("-c", "import sys; print(f'{sys.version_info[0]}.{sys.version_info[1]}.{sys.version_info[2]}')")) 2>$null
                if ($LASTEXITCODE -eq 0 -and $ver -match "^3\.(\d+)\.(\d+)$") {
                    $minor = [int]$Matches[1]
                    if ($minor -ge 10) {
                        return @{ Cmd = $c.cmd; Args = $c.args; Version = $ver.Trim(); Minor = $minor }
                    }
                }
            } catch {}
        }
    }
    return $null
}

function Ensure-Python {
    $py = Find-Python
    if ($py) {
        Ok-Log "Detected Python $($py.Version) ($($py.Cmd) $($py.Args -join ' '))"
        return $py
    }
    Warn-Log "Python 3.10+ not found on this laptop."
    if (Get-Command winget -ErrorAction SilentlyContinue) {
        Step-Log "Attempting automatic installation of Python 3.12 via winget..."
        & winget install -e --id Python.Python.3.12 --accept-package-agreements --accept-source-agreements | Out-Host
        $env:Path = [System.Environment]::GetEnvironmentVariable("Path", "Machine") + ";" + [System.Environment]::GetEnvironmentVariable("Path", "User")
        $py = Find-Python
        if ($py) {
            Ok-Log "Python $($py.Version) installed successfully!"
            return $py
        }
    }
    Err-Log "Please install Python from https://www.python.org/downloads/ (CHECK 'Add python.exe to PATH'), then re-run this script."
    Start-Process "https://www.python.org/downloads/"
    throw "Python not installed"
}

function Ensure-Repo([string]$Root) {
    if (Test-Path (Join-Path $Root "backend\app\main.py")) {
        Ok-Log "Project folder ready: $Root"
        return $Root
    }
    $parent = Split-Path -Parent $Root
    New-Item -ItemType Directory -Force -Path $parent | Out-Null

    if (Get-Command git -ErrorAction SilentlyContinue) {
        Step-Log "Cloning ONYX repository from GitHub into $Root ..."
        & git clone $REPO_URL $Root | Out-Host
        if ($LASTEXITCODE -eq 0 -and (Test-Path (Join-Path $Root "backend\app\main.py"))) {
            Ok-Log "Repository cloned successfully."
            return $Root
        }
        Warn-Log "git clone failed; falling back to direct ZIP download..."
    }

    Step-Log "Downloading latest ONYX project ZIP from GitHub..."
    $zipPath = Join-Path $env:TEMP "onyx_main_$(Get-Random).zip"
    $extractDir = Join-Path $env:TEMP "onyx_extract_$(Get-Random)"
    Invoke-WebRequest -Uri $ZIP_URL -OutFile $zipPath -UseBasicParsing
    Step-Log "Extracting archive..."
    Expand-Archive -Path $zipPath -DestinationPath $extractDir -Force
    $inner = Get-ChildItem -Path $extractDir -Directory | Select-Object -First 1
    if (-not $inner) { throw "Downloaded ZIP archive appears empty." }
    if (Test-Path $Root) { Remove-Item -Recurse -Force $Root }
    Move-Item -Path $inner.FullName -Destination $Root
    Remove-Item -Force $zipPath -ErrorAction SilentlyContinue
    Remove-Item -Recurse -Force $extractDir -ErrorAction SilentlyContinue
    Ok-Log "Project extracted to $Root"
    return $Root
}

function Setup-BackendEnv([string]$Root, $Py) {
    $backendDir = Join-Path $Root "backend"
    $venvDir = Join-Path $backendDir ".venv"
    $venvPython = Join-Path $venvDir "Scripts\python.exe"

    if (-not (Test-Path $venvPython)) {
        Step-Log "Creating isolated Python virtual environment ($venvDir)..."
        & $Py.Cmd @($Py.Args + @("-m", "venv", $venvDir)) | Out-Host
        if ($LASTEXITCODE -ne 0) { throw "Failed to create Python virtual environment." }
        Ok-Log "Virtual environment created."
    } else {
        Ok-Log "Existing virtual environment found."
    }

    $reqFile = if ($Py.Minor -ge 13 -and (Test-Path (Join-Path $backendDir "requirements-py315.txt"))) {
        Join-Path $backendDir "requirements-py315.txt"
    } else {
        Join-Path $backendDir "requirements.txt"
    }

    # Fast path: if all required packages are already installed and import cleanly, skip re-downloading
    $verifyCmd = "import fastapi, uvicorn, websockets, sqlalchemy, pydantic, jwt, bcrypt, cryptography, jdatetime, qrcode, PIL, openpyxl, xlrd, reportlab, arabic_reshaper, bidi; print('VERIFIED')"
    $prevErr = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    $null = & $venvPython -c $verifyCmd 2>&1
    $alreadyOk = ($LASTEXITCODE -eq 0)
    $ErrorActionPreference = $prevErr

    if ($alreadyOk) {
        Ok-Log "All backend packages are already installed and verified! (Skipping download)"
    } else {
        # Auto-detect Windows system HTTP proxy (e.g., v2ray / Nekoray / Clash) if not already in env
        if (-not $env:HTTPS_PROXY -and -not $env:HTTP_PROXY) {
            try {
                $ie = Get-ItemProperty -Path "HKCU:\Software\Microsoft\Windows\CurrentVersion\Internet Settings" -ErrorAction SilentlyContinue
                if ($ie -and $ie.ProxyEnable -eq 1 -and $ie.ProxyServer) {
                    $ps = "$($ie.ProxyServer)".Trim()
                    if ($ps -match "https=([^;]+)") { $ps = $Matches[1] }
                    elseif ($ps -match "http=([^;]+)") { $ps = $Matches[1] }
                    if ($ps -notmatch "^https?://") { $ps = "http://$ps" }
                    $env:HTTP_PROXY = $ps
                    $env:HTTPS_PROXY = $ps
                    Ok-Log "Detected Windows proxy and configured pip to use: $ps"
                }
            } catch {}
        }

        $mirrors = @(
            @{ Name = "Official PyPI";        Url = "https://pypi.org/simple";                                Host = "pypi.org" },
            @{ Name = "Aliyun Mirror";        Url = "https://mirrors.aliyun.com/pypi/simple";                 Host = "mirrors.aliyun.com" },
            @{ Name = "Tsinghua Mirror";      Url = "https://pypi.tuna.tsinghua.edu.cn/simple";               Host = "pypi.tuna.tsinghua.edu.cn" },
            @{ Name = "Runflare (IR Mirror)"; Url = "https://mirror-pypi.runflare.com/simple";                Host = "mirror-pypi.runflare.com" },
            @{ Name = "Liara (IR Mirror)";    Url = "https://package-mirror.liara.ir/repository/pypi/simple"; Host = "package-mirror.liara.ir" }
        )

        $installed = $false
        while (-not $installed) {
            foreach ($m in $mirrors) {
                Step-Log "Testing mirror: $($m.Name) ..."
                $reachable = $false
                try {
                    $probe = Invoke-WebRequest -Uri "$($m.Url)/fastapi/" -Method Get -TimeoutSec 6 -UseBasicParsing -ErrorAction Stop
                    if ($probe.StatusCode -ge 200 -and $probe.StatusCode -lt 400) { $reachable = $true }
                } catch {}
                if (-not $reachable) {
                    Warn-Log "$($m.Name) is unreachable or too slow. Trying next mirror..."
                    continue
                }

                Step-Log "Installing packages from $($m.Name) (timeout=120s, prefer-binary)..."
                $pipArgs = @(
                    "-m", "pip", "install",
                    "--default-timeout=120",
                    "--retries", "5",
                    "--prefer-binary",
                    "--index-url", $m.Url,
                    "--trusted-host", $m.Host,
                    "-r", $reqFile
                )
                $prevErr2 = $ErrorActionPreference
                $ErrorActionPreference = "Continue"
                & $venvPython @pipArgs | Out-Host
                $rc = $LASTEXITCODE
                $ErrorActionPreference = $prevErr2

                if ($rc -eq 0) {
                    Ok-Log "Installed successfully from $($m.Name)!"
                    $installed = $true
                    break
                }
                Warn-Log "Install from $($m.Name) failed (code $rc). Switching to next mirror..."
            }

            if (-not $installed) {
                Err-Log "All PyPI mirrors timed out or failed."
                Write-Host ""
                Write-Host "Options to fix internet download:" -ForegroundColor Yellow
                Write-Host "  - Type a local proxy URL (example: http://127.0.0.1:10809 or http://127.0.0.1:2080)" -ForegroundColor Gray
                Write-Host "  - Or turn ON/OFF your VPN and press Enter to retry all mirrors" -ForegroundColor Gray
                Write-Host "  - Or type Q to exit" -ForegroundColor Gray
                $reply = Read-Host "Proxy URL / Enter to retry / Q to quit"
                if ($reply -match "^[Qq]$") { throw "Installation cancelled by user (PyPI unreachable)." }
                if ($reply.Trim()) {
                    $px = $reply.Trim()
                    if ($px -notmatch "^https?://") { $px = "http://$px" }
                    $env:HTTP_PROXY = $px
                    $env:HTTPS_PROXY = $px
                    Ok-Log "Using custom proxy: $px"
                }
            }
        }

        Step-Log "Verifying core Python module imports..."
        & $venvPython -c $verifyCmd | Out-Null
        if ($LASTEXITCODE -ne 0) { throw "One or more core backend modules failed to import." }
        Ok-Log "All core backend modules verified successfully!"
    }

    # Ensure .env exists (never overwrite user config/secrets!)
    $envPath = Join-Path $backendDir ".env"
    if (-not (Test-Path $envPath)) {
        Step-Log "Creating default backend\.env with secure random SECRET_KEY..."
        $bytes = New-Object byte[] 48
        [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
        $secret = [Convert]::ToBase64String($bytes).Replace("+","-").Replace("/","_").TrimEnd("=")
        $envContent = @(
            "SECRET_KEY=$secret"
            "DEFAULT_ADMIN_USERNAME=admin"
            "DEFAULT_ADMIN_PASSWORD=Onyx@Admin2026!"
            "CORS_ORIGINS=*"
            "PUBLIC_BASE_URL=http://localhost:$Port"
        ) -join "`r`n"
        Set-Content -Path $envPath -Value $envContent -Encoding UTF8
        Ok-Log "Created backend\.env (existing DB/keys are untouched)."
    }

    return $venvPython
}

function Get-PrimaryLanIPs {
    $ips = @()
    try {
        $configs = Get-NetIPConfiguration | Where-Object {
            $_.IPv4Address -and $_.IPv4DefaultGateway -and
            $_.NetAdapter.Status -eq "Up" -and
            $_.InterfaceAlias -notmatch "Loopback|vEthernet|WSL|Docker|VirtualBox|VMware|TAP|TUN|Tailscale"
        } | Sort-Object { if ($_.InterfaceAlias -match "Wi-Fi|Wireless|WLAN") { 0 } else { 1 } }
        foreach ($cfg in $configs) {
            foreach ($addr in $cfg.IPv4Address) {
                if ($addr.IPAddress -notmatch "^(127\.|169\.254\.)") {
                    $ips += [PSCustomObject]@{ Alias = $cfg.InterfaceAlias; IP = $addr.IPAddress }
                }
            }
        }
    } catch {}
    if ($ips.Count -eq 0) {
        try {
            $fallback = Get-NetIPAddress -AddressFamily IPv4 | Where-Object {
                $_.IPAddress -notmatch "^(127\.|169\.254\.)"
            } | Select-Object -First 3
            foreach ($f in $fallback) {
                $ips += [PSCustomObject]@{ Alias = $f.InterfaceAlias; IP = $f.IPAddress }
            }
        } catch {}
    }
    return $ips
}

function Find-AvailablePort([int]$StartPort) {
    for ($p = $StartPort; $p -lt ($StartPort + 10); $p++) {
        $busy = $false
        try {
            $listener = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Any, $p)
            $listener.Start()
            $listener.Stop()
        } catch {
            $busy = $true
        }
        if (-not $busy) { return $p }
    }
    return $StartPort
}

function Write-ConnectionCard([string]$Root, [string]$LanIp, [int]$ServerPort, [bool]$WebRunning) {
    $cardPath = Join-Path $Root "ONYX_Connection_Card.html"
    $apiUrl = "http://${LanIp}:${ServerPort}"
    $healthUrl = "${apiUrl}/health"
    $docsUrl = "http://localhost:${ServerPort}/docs"
    $webHtml = if ($WebRunning) {
        "<div class='row'><span>پنل مدیریت وب</span><a href='http://localhost:5173/admin' target='_blank'>http://localhost:5173/admin</a></div>"
    } else { "" }

    $html = @"
<!doctype html>
<html lang="fa" dir="rtl">
<head>
<meta charset="UTF-8" />
<meta name="viewport" content="width=device-width,initial-scale=1" />
<title>ONYX — اطلاعات اتصال اپلیکیشن اندروید</title>
<style>
  body{margin:0;background:#080808;color:#fff;font-family:Tahoma,system-ui,sans-serif;display:flex;align-items:center;justify-content:center;min-height:100vh;padding:20px;}
  .card{width:min(540px,100%);background:linear-gradient(160deg,#1b1811,#101010);border:1px solid rgba(212,175,82,.5);border-radius:20px;padding:28px;box-shadow:0 24px 70px rgba(0,0,0,.8);text-align:center;}
  .brand{letter-spacing:.28em;color:#f5d98a;font-size:28px;font-weight:700;}
  .sub{letter-spacing:.22em;color:#d4af52;font-size:11px;margin-bottom:18px;}
  .status{display:inline-block;padding:6px 14px;border-radius:99px;background:rgba(56,184,124,.15);border:1px solid rgba(56,184,124,.45);color:#69e0a6;font-size:13px;font-weight:700;margin-bottom:18px;}
  .urlbox{background:#090909;border:1px solid #d4af52;border-radius:12px;padding:14px;direction:ltr;font-family:Consolas,monospace;font-size:20px;color:#f5d98a;font-weight:700;margin:8px 0 12px;}
  button{background:linear-gradient(135deg,#f5d98a,#967126);color:#080808;border:0;padding:10px 20px;border-radius:9px;font-weight:700;cursor:pointer;font-size:14px;margin:4px;}
  .rows{text-align:right;margin-top:18px;border-top:1px solid rgba(212,175,82,.2);padding-top:12px;}
  .row{display:flex;justify-content:space-between;align-items:center;padding:8px 0;border-bottom:1px solid rgba(255,255,255,.06);font-size:13px;gap:10px;}
  .row a,.row code{direction:ltr;color:#f5d98a;}
  .foot{margin-top:18px;font-size:11px;color:#888;}
</style>
</head>
<body>
<div class="card">
  <div class="brand">ONYX</div>
  <div class="sub">OMID GOLD &amp; JEWELRY</div>
  <div class="status">سرور مرکزی فعال و آماده اتصال گوشی ✓</div>
  <div style="font-size:13px;color:#b8b8b8;">این آدرس را دقیقاً در فیلد «آدرس سرور مرکزی» اپلیکیشن اندروید وارد کنید:</div>
  <div class="urlbox" id="u">$apiUrl</div>
  <button onclick="navigator.clipboard.writeText('$apiUrl').then(()=>this.textContent='کپی شد ✓')">کپی آدرس سرور</button>
  <button onclick="window.open('$healthUrl','_blank')">تست سلامت سرور</button>
  <div class="rows">
    <div class="row"><span>نام کاربری پیش‌فرض</span><code>admin</code></div>
    <div class="row"><span>رمز عبور پیش‌فرض</span><code>Onyx@Admin2026!</code></div>
    <div class="row"><span>مستندات Swagger API</span><a href="$docsUrl" target="_blank">$docsUrl</a></div>
    $webHtml
    <div class="row"><span>تست از مرورگر گوشی</span><a href="$healthUrl" target="_blank">$healthUrl</a></div>
  </div>
  <div class="foot">Designed &amp; Developed by Pezhman Aminpour · ONYX v1.0.0</div>
</div>
</body>
</html>
"@
    Set-Content -Path $cardPath -Value $html -Encoding UTF8
    return $cardPath
}

function Create-DesktopShortcuts([string]$Root, [string]$CardPath) {
    try {
        $desktop = [Environment]::GetFolderPath("Desktop")
        $wsh = New-Object -ComObject WScript.Shell

        $managerPath = Join-Path $Root "scripts\ONYX_Manager.ps1"
        $s1 = $wsh.CreateShortcut((Join-Path $desktop "ONYX Server.lnk"))
        $s1.TargetPath = "powershell.exe"
        $s1.Arguments = "-NoProfile -ExecutionPolicy Bypass -File `"$managerPath`" -Action menu"
        $s1.WorkingDirectory = $Root
        $s1.Description = "Start and Manage ONYX Enterprise Server"
        $s1.Save()

        if (Test-Path $CardPath) {
            $s2 = $wsh.CreateShortcut((Join-Path $desktop "ONYX Connection Card.lnk"))
            $s2.TargetPath = $CardPath
            $s2.Description = "View ONYX Android App Connection URL & Credentials"
            $s2.Save()
        }
        Ok-Log "Desktop shortcuts created: 'ONYX Server' & 'ONYX Connection Card'."
    } catch {
        Warn-Log "Could not create desktop shortcuts: $($_.Exception.Message)"
    }
}

function Backup-OnyxData([string]$Root) {
    New-Item -ItemType Directory -Force -Path $BACKUP_ROOT | Out-Null
    $stamp = Get-Date -Format "yyyyMMdd_HHmmss"
    $stage = Join-Path $env:TEMP "onyx_bkp_stage_$stamp"
    New-Item -ItemType Directory -Force -Path $stage | Out-Null

    $items = @(
        "backend\.env",
        "backend\app\onyx.db",
        "backend\app\onyx.db-wal",
        "backend\app\onyx.db-shm",
        "backend\app\keys",
        "backend\app\static\uploads",
        "backend\app\backups"
    )
    $copied = 0
    foreach ($rel in $items) {
        $src = Join-Path $Root $rel
        if (Test-Path $src) {
            $dst = Join-Path $stage ($rel -replace "\\", "_")
            Copy-Item -Path $src -Destination $dst -Recurse -Force
            $copied++
        }
    }
    if ($copied -eq 0) {
        Warn-Log "No runtime data files found to back up yet (start the server at least once first)."
        Remove-Item -Recurse -Force $stage -ErrorAction SilentlyContinue
        return
    }
    $zipFile = Join-Path $BACKUP_ROOT "ONYX_LocalBackup_$stamp.zip"
    Compress-Archive -Path "$stage\*" -DestinationPath $zipFile -Force
    Remove-Item -Recurse -Force $stage -ErrorAction SilentlyContinue
    Ok-Log "Backup saved safely: $zipFile"
}

function Run-Diagnostics([string]$Root, [string]$VenvPython, [int]$ServerPort) {
    Step-Log "Running ONYX Diagnostics & pytest suite..."
    $backendDir = Join-Path $Root "backend"
    Push-Location $backendDir
    try {
        $env:PYTHONPATH = "."
        & $VenvPython -m pytest -v
    } finally {
        Pop-Location
    }
    Write-Host ""
    Step-Log "Network Interfaces (IPv4):"
    Get-PrimaryLanIPs | Format-Table -AutoSize
    Step-Log "Firewall Rule Status:"
    Get-NetFirewallRule -DisplayName "$FW_RULE_API*" -ErrorAction SilentlyContinue | Select-Object DisplayName, Enabled, Action | Format-Table -AutoSize
    try {
        $resp = Invoke-RestMethod -Uri "http://127.0.0.1:$ServerPort/health" -TimeoutSec 2
        Ok-Log "Live Server /health responded OK: $($resp.brand) v$($resp.version)"
    } catch {
        Warn-Log "No server currently listening on port $ServerPort."
    }
}

function Start-OnyxServer([string]$Root, [string]$VenvPython, [int]$PreferredPort, [switch]$WithWeb) {
    $activePort = Find-AvailablePort $PreferredPort
    if ($activePort -ne $PreferredPort) {
        Warn-Log "Port $PreferredPort is already in use; automatically switching to port $activePort."
    }
    Ensure-AdminForFirewall $activePort | Out-Null

    $ips = Get-PrimaryLanIPs
    $primaryIp = if ($ips.Count -gt 0) { $ips[0].IP } else { "127.0.0.1" }

    $webProc = $null
    $webStarted = $false
    if ($WithWeb) {
        if (Get-Command npm -ErrorAction SilentlyContinue) {
            $webDir = Join-Path $Root "web"
            if (-not (Test-Path (Join-Path $webDir "node_modules"))) {
                Step-Log "Installing Web Storefront & Admin npm dependencies..."
                Push-Location $webDir
                & npm install
                Pop-Location
            }
            Step-Log "Launching Web Storefront & Admin Panel on http://localhost:5173 ..."
            $webProc = Start-Process -FilePath "cmd.exe" -ArgumentList "/c cd /d `"$webDir`" && npm run dev" -PassThru
            $webStarted = $true
        } else {
            Warn-Log "Node.js/npm not found; starting API backend only."
        }
    }

    $cardPath = Write-ConnectionCard -Root $Root -LanIp $primaryIp -ServerPort $activePort -WebRunning $webStarted
    Create-DesktopShortcuts -Root $Root -CardPath $cardPath

    Write-Host ""
    Write-Host "=================================================================" -ForegroundColor Green
    Write-Host "  READY! ENTER THIS ADDRESS IN YOUR ONYX ANDROID APP:" -ForegroundColor Green
    Write-Host "     http://${primaryIp}:${activePort}" -ForegroundColor Yellow
    if ($ips.Count -gt 1) {
        Write-Host "  Other detected IPs:" -ForegroundColor Gray
        foreach ($i in $ips) { Write-Host "     - $($i.Alias): http://$($i.IP):$activePort" -ForegroundColor Gray }
    }
    Write-Host "  Admin Login  : admin  /  Onyx@Admin2026!" -ForegroundColor Cyan
    Write-Host "  Health Test  : http://${primaryIp}:${activePort}/health" -ForegroundColor Cyan
    Write-Host "  Swagger Docs : http://localhost:${activePort}/docs" -ForegroundColor Cyan
    if ($webStarted) {
        Write-Host "  Web Admin    : http://localhost:5173/admin" -ForegroundColor Cyan
    }
    Write-Host "  IMPORTANT    : Keep this window OPEN while using the app!" -ForegroundColor Yellow
    Write-Host "=================================================================" -ForegroundColor Green
    Write-Host ""

    # Open Connection Card & launch health probe in background once server binds
    Start-Job -ScriptBlock {
        param($Port, $Card)
        for ($i = 0; $i -lt 25; $i++) {
            Start-Sleep -Milliseconds 600
            try {
                $r = Invoke-RestMethod -Uri "http://127.0.0.1:$Port/health" -TimeoutSec 2
                if ($r.status -eq "ok") {
                    Start-Process $Card
                    break
                }
            } catch {}
        }
    } -ArgumentList $activePort, $cardPath | Out-Null

    $backendDir = Join-Path $Root "backend"
    Push-Location $backendDir
    try {
        while ($true) {
            Step-Log "Starting uvicorn on http://0.0.0.0:$activePort ..."
            & $VenvPython -m uvicorn app.main:app --host 0.0.0.0 --port $activePort
            $code = $LASTEXITCODE
            if ($code -eq 0 -or $code -eq -1073741510) { break }
            Warn-Log "Server stopped unexpectedly (exit code $code). Restarting in 3 seconds... (Press Ctrl+C to stop)"
            Start-Sleep -Seconds 3
        }
    } finally {
        Pop-Location
        if ($webProc -and -not $webProc.HasExited) {
            try { Stop-Process -Id $webProc.Id -Force -ErrorAction SilentlyContinue } catch {}
        }
    }
}

function Update-Project([string]$Root) {
    Backup-OnyxData -Root $Root
    if ((Test-Path (Join-Path $Root ".git")) -and (Get-Command git -ErrorAction SilentlyContinue)) {
        Step-Log "Updating project via git pull..."
        Push-Location $Root
        try { & git pull } finally { Pop-Location }
        Ok-Log "Project updated via git."
    } else {
        Warn-Log "Updating project from latest GitHub ZIP while preserving backend\.env, onyx.db, keys & uploads..."
        $tmpZip = Join-Path $env:TEMP "onyx_upd_$(Get-Random).zip"
        $tmpDir = Join-Path $env:TEMP "onyx_upd_dir_$(Get-Random)"
        $preserveDir = Join-Path $env:TEMP "onyx_keep_$(Get-Random)"
        New-Item -ItemType Directory -Force -Path $preserveDir | Out-Null
        $keepPaths = @("backend\.env", "backend\app\onyx.db", "backend\app\onyx.db-wal", "backend\app\onyx.db-shm", "backend\app\keys", "backend\app\static\uploads", "backend\app\backups")
        foreach ($rel in $keepPaths) {
            $src = Join-Path $Root $rel
            if (Test-Path $src) {
                $dst = Join-Path $preserveDir $rel
                New-Item -ItemType Directory -Force -Path (Split-Path -Parent $dst) | Out-Null
                Copy-Item -Path $src -Destination $dst -Recurse -Force
            }
        }
        try {
            Invoke-WebRequest -Uri $ZIP_URL -OutFile $tmpZip -UseBasicParsing
            Expand-Archive -Path $tmpZip -DestinationPath $tmpDir -Force
            $inner = Get-ChildItem -Path $tmpDir -Directory | Select-Object -First 1
            if (-not $inner) { throw "Downloaded update archive is empty." }
            Copy-Item -Path "$($inner.FullName)\*" -Destination $Root -Recurse -Force
            # Restore preserved runtime data and keys unconditionally
            foreach ($rel in $keepPaths) {
                $saved = Join-Path $preserveDir $rel
                if (Test-Path $saved) {
                    $target = Join-Path $Root $rel
                    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $target) | Out-Null
                    Copy-Item -Path $saved -Destination $target -Recurse -Force
                }
            }
            Ok-Log "Project files updated safely (your database, .env, keys & uploads were preserved)."
        } finally {
            Remove-Item -Force $tmpZip -ErrorAction SilentlyContinue
            Remove-Item -Recurse -Force $tmpDir -ErrorAction SilentlyContinue
            Remove-Item -Recurse -Force $preserveDir -ErrorAction SilentlyContinue
        }
    }
}

# ── Main Flow ─────────────────────────────────────────────────────────────────
try {
    Write-Banner
    $Root = [string](Get-ProjectRoot | Select-Object -Last 1)
    $Py = Ensure-Python | Select-Object -Last 1
    $Root = [string](Ensure-Repo $Root | Select-Object -Last 1)
    Setup-BackendEnv -Root $Root -Py $Py | Out-Null
    $VenvPython = Join-Path $Root "backend\.venv\Scripts\python.exe"
    if (-not (Test-Path $VenvPython)) { throw "Virtual environment Python not found at: $VenvPython" }

    if ($Action -eq "auto") {
        Start-OnyxServer -Root $Root -VenvPython $VenvPython -PreferredPort $Port
        exit 0
    }
    if ($Action -eq "start")  { Start-OnyxServer -Root $Root -VenvPython $VenvPython -PreferredPort $Port; exit 0 }
    if ($Action -eq "full")   { Start-OnyxServer -Root $Root -VenvPython $VenvPython -PreferredPort $Port -WithWeb; exit 0 }
    if ($Action -eq "backup") { Backup-OnyxData -Root $Root; exit 0 }
    if ($Action -eq "diag")   { Run-Diagnostics -Root $Root -VenvPython $VenvPython -ServerPort $Port; exit 0 }
    if ($Action -eq "update") { Update-Project -Root $Root; exit 0 }
    if ($Action -eq "card") {
        $ips = Get-PrimaryLanIPs
        $pip = if ($ips.Count -gt 0) { $ips[0].IP } else { "127.0.0.1" }
        $cp = Write-ConnectionCard -Root $Root -LanIp $pip -ServerPort $Port -WebRunning $false
        Start-Process $cp
        exit 0
    }

    # Interactive Management Menu
    while ($true) {
        Write-Banner
        $ips = Get-PrimaryLanIPs
        $pip = if ($ips.Count -gt 0) { $ips[0].IP } else { "N/A" }
        Write-Host "  Project Root : $Root" -ForegroundColor Gray
        Write-Host "  Python       : $($Py.Version)" -ForegroundColor Gray
        Write-Host "  Laptop IP    : $pip  ->  http://${pip}:${Port}" -ForegroundColor Yellow
        Write-Host ""
        Write-Host "  [1] Start ONYX Backend Server (for Android App)" -ForegroundColor White
        Write-Host "  [2] Start Backend + Web Storefront & Admin Panel" -ForegroundColor White
        Write-Host "  [3] Open Connection Card & Configure Firewall" -ForegroundColor White
        Write-Host "  [4] Create Instant Full Backup (DB + Keys + Uploads)" -ForegroundColor White
        Write-Host "  [5] Run Diagnostics & Tests (pytest + Network Check)" -ForegroundColor White
        Write-Host "  [6] Safely Update Project from GitHub" -ForegroundColor White
        Write-Host "  [0] Exit" -ForegroundColor DarkGray
        Write-Host ""
        $choice = Read-Host "Select option [1-6, 0]"
        switch ($choice) {
            "1" { Start-OnyxServer -Root $Root -VenvPython $VenvPython -PreferredPort $Port }
            "2" { Start-OnyxServer -Root $Root -VenvPython $VenvPython -PreferredPort $Port -WithWeb }
            "3" {
                Ensure-AdminForFirewall $Port | Out-Null
                $cp = Write-ConnectionCard -Root $Root -LanIp $pip -ServerPort $Port -WebRunning $false
                Start-Process $cp
                Read-Host "Press Enter to return to menu..."
            }
            "4" { Backup-OnyxData -Root $Root; Read-Host "Press Enter to return to menu..." }
            "5" { Run-Diagnostics -Root $Root -VenvPython $VenvPython -ServerPort $Port; Read-Host "Press Enter to return to menu..." }
            "6" {
                Update-Project -Root $Root
                Setup-BackendEnv -Root $Root -Py $Py | Out-Null
                $VenvPython = Join-Path $Root "backend\.venv\Scripts\python.exe"
                Read-Host "Press Enter to return to menu..."
            }
            "0" { exit 0 }
            default { Warn-Log "Invalid option."; Start-Sleep -Seconds 1 }
        }
    }
} catch {
    Err-Log "Setup failed: $($_.Exception.Message)"
    if (-not $NoPause) { Read-Host "Press Enter to exit" }
    exit 1
}
