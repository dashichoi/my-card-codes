param([Parameter(Mandatory=$true)][string]$Directory)
$ErrorActionPreference = 'Stop'
$resolved = (Resolve-Path -LiteralPath $Directory).Path
foreach ($name in @('keystore.properties', 'cardmanager-release.jks')) {
    if (-not (Test-Path -LiteralPath (Join-Path $resolved $name) -PathType Leaf)) {
        throw "Missing signing package file: $name"
    }
}
[Environment]::SetEnvironmentVariable('CARD_MANAGER_SIGNING_DIR', $resolved, 'User')
$env:CARD_MANAGER_SIGNING_DIR = $resolved
Write-Host 'Signing directory configured. Restart Android Studio and terminals before building.'
