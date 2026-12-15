# Run from any directory. All NFC and network tests use local doubles or loopback.
[CmdletBinding()]
param([string]$Python = 'python.exe', [switch]$Web)
$ErrorActionPreference = 'Stop'
if (!$env:JAVA_HOME -or !$env:ANDROID_HOME) {throw 'Set JAVA_HOME (JDK 21) and ANDROID_HOME (SDK 35) first.'}
$env:PYTHONUTF8 = '1'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$env:CATRELAY_RECEIPTS = Join-Path $PSScriptRoot 'offline-results\web'
function Invoke-RelayPythonCheck([string[]]$Arguments) {
    Write-Output ("== python " + ($Arguments -join ' '))
    & $Python -B @Arguments
    if ($LASTEXITCODE -ne 0) {throw "Failed: $Arguments"}
}
Push-Location -LiteralPath $PSScriptRoot
try {
    Invoke-RelayPythonCheck @('-c','import flask, PIL, werkzeug')
    & "$PSScriptRoot\android\hardware-tests\check.ps1"
    Invoke-RelayPythonCheck @('tests/controller_check.py')
    Invoke-RelayPythonCheck @('tests/session_check.py')
    Invoke-RelayPythonCheck @('tests/roundtrip_check.py')
    Invoke-RelayPythonCheck @('-m','unittest','discover','-s','tests','-v')
    if ($Web) {
        Invoke-RelayPythonCheck @('tests/fixture.py')
        Invoke-RelayPythonCheck @('tests/fixture.py','--create')
        Invoke-RelayPythonCheck @('tests/fixture.py','--field')
        Invoke-RelayPythonCheck @('tests/test_android_web.py')
        Invoke-RelayPythonCheck @('tests/demo_browser.py')
    }
    Write-Output 'PASS local checks (no physical NFC)'
} finally {
    Pop-Location
}
