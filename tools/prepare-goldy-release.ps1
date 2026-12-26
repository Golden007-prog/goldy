[CmdletBinding()]
param(
    [string]$Apk = 'androidApp/build/outputs/apk/release/androidApp-release.apk',
    [string]$BuildTools = "$env:LOCALAPPDATA/Android/Sdk/build-tools/35.0.0"
)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path -LiteralPath "$PSScriptRoot/..").Path
Push-Location -LiteralPath $root
try {
    $file = (Resolve-Path -LiteralPath $Apk).Path
    $android = Get-Content -LiteralPath 'vercel-portal/public/.well-known/assetlinks.json' -Raw | ConvertFrom-Json
    $expected = $android[0].target.sha256_cert_fingerprints[0].Replace(':','')
    $certificate = & "$BuildTools/apksigner.bat" verify --verbose --print-certs $file
    if ($LASTEXITCODE -ne 0 -or !$expected -or !($certificate -match "^Signer #1 certificate SHA-256 digest: $expected$") -or
        !($certificate -match 'Verified using v2 .+true$') -or !($certificate -match 'Verified using v3 .+true$')) {
        throw 'Release signing verification failed. Check the certificate against Android App Links.'
    }
    $badging = & "$BuildTools/aapt.exe" dump badging $file
    if ($LASTEXITCODE -ne 0 -or $badging[0] -notmatch "^package: name='in\.goldenskaraoke\.sankalp' versionCode='11' versionName='5\.2\.0'" -or
        $badging -match '^application-debuggable') { throw 'Unexpected application, version or debug flags.' }
    $filename = 'goldy-5.2.0.apk'
    $public = New-Item -ItemType Directory -Path 'vercel-portal/public/downloads' -Force
    $target = Join-Path $public.FullName $filename
    $digest = (Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash.ToLowerInvariant()
    Copy-Item -LiteralPath $file -Destination $target -Force
    if ((Get-FileHash -LiteralPath $target).Hash -ne $digest) { throw 'Copy verification failed.' }
    Set-Content -LiteralPath (Join-Path $public.FullName 'goldy-5.2.0.sha256') -Encoding ascii -Value "$digest  $filename"
    Write-Output "Verified Android 5.2.0 build 11, SHA-256 $digest"
} finally {
    Pop-Location
}
