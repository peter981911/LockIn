<#
.SYNOPSIS
    Silent, reversible Windows hosts-file blocker for Reddit (and optional YouTube).
.DESCRIPTION
    Adds/removes a clearly marked block section inside the Windows hosts file.
    Requires Administrator privileges for -Mode enable and -Mode disable.
    Note: Blocking youtube.com via hosts kills ALL YouTube (including learning videos).
    To kill ONLY Shorts/feeds while keeping intentional search, omit -IncludeYouTube
    and use Unhook + LeechBlock NG in your browser alongside NextDNS.
.EXAMPLE
    .\windows\focus-block.ps1 -Mode status
    .\windows\focus-block.ps1 -Mode enable
    .\windows\focus-block.ps1 -Mode enable -IncludeYouTube
    .\windows\focus-block.ps1 -Mode disable
#>
[CmdletBinding()]
param(
    [ValidateSet("status", "enable", "disable")]
    [string]$Mode = "status",

    [switch]$IncludeYouTube
)

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

$HostsPath = Join-Path $env:SystemRoot "System32\drivers\etc\hosts"
$BackupPath = Join-Path $env:SystemRoot "System32\drivers\etc\hosts.productive-backup"
$StartMarker = "# >>> PRODUCTIVE-FOCUS-BLOCK START >>>"
$EndMarker   = "# <<< PRODUCTIVE-FOCUS-BLOCK END <<<"

$RedditDomains = @(
    "reddit.com",
    "www.reddit.com",
    "old.reddit.com",
    "new.reddit.com",
    "sh.reddit.com",
    "m.reddit.com",
    "i.reddit.com",
    "redd.it",
    "www.redd.it",
    "v.redd.it",
    "i.redd.it",
    "preview.redd.it"
)

$YouTubeDomains = @(
    "youtube.com",
    "www.youtube.com",
    "m.youtube.com",
    "music.youtube.com",
    "youtu.be",
    "youtube-nocookie.com",
    "www.youtube-nocookie.com"
)

function Test-IsAdmin {
    $identity = [Security.Principal.WindowsIdentity]::GetCurrent()
    $principal = New-Object Security.Principal.WindowsPrincipal($identity)
    return $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
}

function Remove-BlockSection {
    param([string]$Content)
    $pattern = "(?s)\r?\n?$([regex]::Escape($StartMarker)).*?$([regex]::Escape($EndMarker))\r?\n?"
    return ([regex]::Replace($Content, $pattern, "`r`n")).TrimEnd() + "`r`n"
}

if (-not (Test-Path -LiteralPath $HostsPath)) {
    Write-Error "Hosts file not found at $HostsPath"
    exit 1
}

$raw = Get-Content -LiteralPath $HostsPath -Raw
if ($null -eq $raw) {
    $raw = ""
}
$isEnabled = $raw -match [regex]::Escape($StartMarker)

if ($Mode -eq "status") {
    if ($isEnabled) {
        $hasYT = $raw -match "(?m)^0\.0\.0\.0\s+youtube\.com\s*$"
        Write-Host "Focus block: ENABLED (Reddit$(if ($hasYT) { ' + YouTube' } else { ' only' }))" -ForegroundColor Green
    } else {
        Write-Host "Focus block: DISABLED" -ForegroundColor Yellow
    }
    exit 0
}

if (-not (Test-IsAdmin)) {
    Write-Error "Administrator privileges required for '-Mode $Mode'. Re-open PowerShell as Administrator and retry."
    exit 1
}

if (-not (Test-Path -LiteralPath $BackupPath)) {
    Copy-Item -LiteralPath $HostsPath -Destination $BackupPath -Force
    Write-Host "Backup saved to $BackupPath"
}

$cleaned = Remove-BlockSection -Content $raw

if ($Mode -eq "disable") {
    Set-Content -LiteralPath $HostsPath -Value $cleaned -Encoding ascii -NoNewline
    ipconfig /flushdns | Out-Null
    Write-Host "Focus block DISABLED and DNS cache flushed." -ForegroundColor Yellow
    exit 0
}

$domains = @($RedditDomains)
if ($IncludeYouTube) {
    $domains += $YouTubeDomains
}

$lines = @($StartMarker)
foreach ($d in $domains) {
    $lines += "0.0.0.0 $d"
    $lines += ":: $d"
}
$lines += $EndMarker
$blockText = ($lines -join "`r`n") + "`r`n"

$updated = $cleaned.TrimEnd() + "`r`n`r`n" + $blockText
Set-Content -LiteralPath $HostsPath -Value $updated -Encoding ascii -NoNewline
ipconfig /flushdns | Out-Null

Write-Host "Focus block ENABLED ($($domains.Count) domains) and DNS cache flushed." -ForegroundColor Green
if (-not $IncludeYouTube) {
    Write-Host "Note: YouTube left unblocked for intentional learning. Pair with Unhook + LeechBlock NG to kill Shorts/feeds."
}
