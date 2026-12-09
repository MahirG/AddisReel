# Installs a per-user scheduled task; no administrator privileges required.
param([switch]$StartNow)
$ErrorActionPreference = 'Stop'
$homeDir = Join-Path $env:LOCALAPPDATA 'AddisReel\HyperEncode'
New-Item -ItemType Directory -Path $homeDir -Force | Out-Null
foreach ($program in @('python.exe','ffmpeg.exe','ffprobe.exe')) {
    Get-Command $program -ErrorAction Stop | Out-Null
}
$secret = Read-Host 'Enter the existing AddisReel processor token (not your admin password)' -AsSecureString
if ($secret.Length -lt 32) { $secret.Dispose(); throw 'Processor token must have at least 32 characters.' }
try {
    $secret | ConvertFrom-SecureString | Set-Content -LiteralPath (Join-Path $homeDir 'processor.dpapi') -Encoding ASCII -NoNewline
} finally { $secret.Dispose() }
$launcher = Join-Path $PSScriptRoot 'Start-HyperEncode.ps1'
& powershell.exe -NoProfile -File $launcher -Check
if ($LASTEXITCODE -ne 0) { throw 'Prerequisite check failed. Task not installed.' }
$taskName = 'AddisReel HyperEncode'
$user = [System.Security.Principal.WindowsIdentity]::GetCurrent().Name
$action = New-ScheduledTaskAction -Execute 'powershell.exe' -Argument ('-NoProfile -File "' + $launcher + '"') -WorkingDirectory $PSScriptRoot
$trigger = New-ScheduledTaskTrigger -AtLogOn -User $user
$settings = New-ScheduledTaskSettingsSet -MultipleInstances IgnoreNew -RestartCount 3 -RestartInterval (New-TimeSpan -Minutes 1) -ExecutionTimeLimit ([TimeSpan]::Zero) -StartWhenAvailable
Register-ScheduledTask -TaskName $taskName -Action $action -Trigger $trigger -Settings $settings -User $user -RunLevel Limited -Force | Out-Null
if ($StartNow) { Start-ScheduledTask -TaskName $taskName }
Write-Host 'HyperEncode installed for this Windows user. Keep the source folder in its current location.'
Write-Host 'It starts when this user signs in. Keep the PC awake and connected while processing.'
