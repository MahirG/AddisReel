# Run as the same Windows user who configured the processor credential.
param([switch]$Check)
$ErrorActionPreference = 'Stop'
$homeDir = Join-Path $env:LOCALAPPDATA 'AddisReel\HyperEncode'
$secretPath = Join-Path $homeDir 'processor.dpapi'
if (-not (Test-Path -LiteralPath $secretPath)) { throw 'Run Setup-HyperEncode.ps1 first.' }
$secure = Get-Content -LiteralPath $secretPath -Raw | ConvertTo-SecureString
$ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
$exitCode = 1
try {
    $env:PROCESSOR_TOKEN = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr)
    $env:ADDISREEL_CATALOG_URL = 'https://addisreel-catalog.eddieaman475.workers.dev'
    $agent = Join-Path $PSScriptRoot 'hyperencode.py'
    $logDir = Join-Path $homeDir 'logs'
    $python = Get-Command python.exe -ErrorAction Stop
    $argsForAgent = @($agent, '--log-dir', $logDir)
    if ($Check) { $argsForAgent += '--check' }
    & $python.Source @argsForAgent
    $exitCode = $LASTEXITCODE
} finally {
    Remove-Item Env:PROCESSOR_TOKEN -ErrorAction SilentlyContinue
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr)
    $secure.Dispose()
}
exit $exitCode
