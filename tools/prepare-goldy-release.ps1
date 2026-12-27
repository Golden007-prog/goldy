[CmdletBinding()]
param(
    [string]$Apk = 'androidApp/build/outputs/apk/release/androidApp-release.apk',
    [string]$BuildTools = "$env:LOCALAPPDATA/Android/Sdk/build-tools/35.0.0"
)
$ErrorActionPreference = 'Stop'
Push-Location -LiteralPath "$PSScriptRoot/.."
try {
    # The approved environment supplies the independent public certificate and previous APK pins.
    & python -B tools/goldy_release.py stage $Apk --build-tools $BuildTools
    if ($LASTEXITCODE -ne 0) { throw 'Release checks failed. Do not deploy the portal.' }
} finally {
    Pop-Location
}
