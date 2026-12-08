<#
.SYNOPSIS
Packages all nine published libraries as a directly usable Maven repository ZIP.
.EXAMPLE
.\tools\package-release.ps1 -Version v1.4.1 `
  -Repository C:\Users\YOUR_USER\.m2\repository `
  -OutputDirectory build\release-1.4.1 `
  -ShowcaseJar lwjgl3\build\libs\GdxUI-1.4.1.jar

The version must match the already published Maven coordinates, including the v
prefix. The script does not build, publish or upload anything. It requires all 45
publication files, creates explicit Maven ZIP entry paths and reopens every entry
to compare its size and SHA-256 with the source. Existing final outputs are never
overwritten. Use a fresh output directory when repeating the same release.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [ValidatePattern('^[A-Za-z0-9_][A-Za-z0-9_.-]*$')]
    [string]$Version,
    [Parameter(Mandatory = $true)]
    [string]$Repository,
    [Parameter(Mandatory = $true)]
    [string]$OutputDirectory,
    [ValidatePattern('^[A-Za-z0-9_-]+(?:\.[A-Za-z0-9_-]+)+$')]
    [string]$Group = 'com.github.Lzt841.GdxUI',
    [string]$ShowcaseJar
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem

function Get-StreamSha256([System.IO.Stream]$Stream) {
    $algorithm = [System.Security.Cryptography.SHA256]::Create()
    try { return ([BitConverter]::ToString($algorithm.ComputeHash($Stream))).Replace('-', '').ToLowerInvariant() }
    finally { $algorithm.Dispose() }
}

$repositoryRoot = (Resolve-Path -LiteralPath $Repository).ProviderPath
if (-not (Test-Path -LiteralPath $repositoryRoot -PathType Container)) {
    throw 'Repository must be an existing Maven repository root directory.'
}
$outputRoot = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($OutputDirectory)
$displayVersion = $Version -replace '^v(?=[0-9])', ''
$archiveName = "GdxUI-$displayVersion-libraries.zip"
$archivePath = Join-Path $outputRoot $archiveName
$checksumPath = Join-Path $outputRoot 'SHA256SUMS.txt'
$manifestPath = Join-Path $outputRoot 'libraries-manifest.json'
$showcaseName = "GdxUI-$displayVersion-showcase.jar"
$showcasePath = Join-Path $outputRoot $showcaseName
foreach ($destination in @($archivePath, $checksumPath, $manifestPath)) {
    if (Test-Path -LiteralPath $destination) { throw "Output already exists: $destination" }
}
if ($ShowcaseJar) {
    $showcaseSource = (Resolve-Path -LiteralPath $ShowcaseJar).ProviderPath
    if (-not (Test-Path -LiteralPath $showcaseSource -PathType Leaf) -or (Get-Item -LiteralPath $showcaseSource).Length -eq 0) {
        throw 'ShowcaseJar must be a nonempty file.'
    }
    if (-not [string]::Equals($showcaseSource, $showcasePath, [StringComparison]::OrdinalIgnoreCase) -and
        (Test-Path -LiteralPath $showcasePath)) {
        throw "Output already exists: $showcasePath"
    }
}

$modules = @('ui', 'ui-android', 'ui-editor', 'ui-freetype', 'ui-ios', 'ui-lwjgl3',
    'ui-markdown-commonmark', 'ui-svg-android', 'ui-svg-batik')
$artifacts = @()
foreach ($module in $modules) {
    $binarySuffix = if ($module -in @('ui-android', 'ui-svg-android')) { '.aar' } else { '.jar' }
    foreach ($suffix in @($binarySuffix, '-sources.jar', '-javadoc.jar', '.pom', '.module')) {
        $relative = ($Group.Replace('.', '/') + "/$module/$Version/$module-$Version$suffix")
        $source = Join-Path $repositoryRoot $relative
        if (-not (Test-Path -LiteralPath $source -PathType Leaf)) { throw "Missing publication: $relative" }
        $file = Get-Item -LiteralPath $source
        if ($file.Length -eq 0) { throw "Empty publication: $relative" }
        $artifacts += [pscustomobject]@{
            Path = $relative
            Source = $file.FullName
            Bytes = $file.Length
            Sha256 = (Get-FileHash -Algorithm SHA256 -LiteralPath $source).Hash.ToLowerInvariant()
        }
    }
}
if ($artifacts.Count -ne 45) { throw 'Expected exactly 45 publication files.' }

New-Item -ItemType Directory -Path $outputRoot -Force | Out-Null
$temporaryArchive = Join-Path $outputRoot ('.libraries-' + [Guid]::NewGuid().ToString('N') + '.zip')
try {
    $stream = [System.IO.File]::Open($temporaryArchive, [System.IO.FileMode]::CreateNew,
        [System.IO.FileAccess]::ReadWrite, [System.IO.FileShare]::None)
    try {
        $archive = [System.IO.Compression.ZipArchive]::new($stream, [System.IO.Compression.ZipArchiveMode]::Create, $true)
        try {
            foreach ($artifact in $artifacts) {
                $entry = $archive.CreateEntry($artifact.Path, [System.IO.Compression.CompressionLevel]::Optimal)
                $entry.LastWriteTime = [DateTimeOffset]::new(1980, 1, 1, 0, 0, 0, [TimeSpan]::Zero)
                $sourceStream = [System.IO.File]::OpenRead($artifact.Source)
                try {
                    $entryStream = $entry.Open()
                    try { $sourceStream.CopyTo($entryStream) }
                    finally { $entryStream.Dispose() }
                } finally { $sourceStream.Dispose() }
            }
        } finally { $archive.Dispose() }
    } finally { $stream.Dispose() }

    $archive = [System.IO.Compression.ZipFile]::OpenRead($temporaryArchive)
    try {
        if ($archive.Entries.Count -ne 45) { throw 'Packaged ZIP must contain exactly 45 Maven files.' }
        foreach ($artifact in $artifacts) {
            $entry = $archive.GetEntry($artifact.Path)
            if ($null -eq $entry -or $entry.Length -ne $artifact.Bytes) {
                throw "ZIP path or size mismatch: $($artifact.Path)"
            }
            $entryStream = $entry.Open()
            try {
                if ((Get-StreamSha256 $entryStream) -ne $artifact.Sha256) {
                    throw "ZIP checksum mismatch: $($artifact.Path)"
                }
            } finally { $entryStream.Dispose() }
        }
    } finally { $archive.Dispose() }
    Move-Item -LiteralPath $temporaryArchive -Destination $archivePath
} finally {
    # Only this invocation's exact temporary file is removed; no recursive cleanup.
    if (Test-Path -LiteralPath $temporaryArchive -PathType Leaf) {
        Remove-Item -LiteralPath $temporaryArchive
    }
}

if ($ShowcaseJar -and -not [string]::Equals($showcaseSource, $showcasePath, [StringComparison]::OrdinalIgnoreCase)) {
    Copy-Item -LiteralPath $showcaseSource -Destination $showcasePath
}
$checksums = @((Get-FileHash -Algorithm SHA256 -LiteralPath $archivePath).Hash.ToLowerInvariant() + '  ' + $archiveName)
if ($ShowcaseJar) {
    $checksums += (Get-FileHash -Algorithm SHA256 -LiteralPath $showcasePath).Hash.ToLowerInvariant() + '  ' + $showcaseName
}
$utf8 = [System.Text.UTF8Encoding]::new($false)
[System.IO.File]::WriteAllText($checksumPath, ($checksums -join "`n") + "`n", $utf8)
$manifest = [ordered]@{
    Group = $Group
    Version = $Version
    MavenRoot = '.'
    ArtifactCount = $artifacts.Count
    Archive = $archiveName
    Sha256 = (Get-FileHash -Algorithm SHA256 -LiteralPath $archivePath).Hash.ToLowerInvariant()
    Artifacts = @($artifacts | ForEach-Object { [ordered]@{ Path = $_.Path; Bytes = $_.Bytes; Sha256 = $_.Sha256 } })
}
[System.IO.File]::WriteAllText($manifestPath, ($manifest | ConvertTo-Json -Depth 5) + "`n", $utf8)
Write-Output "Packaged and verified 45 Maven files: $archivePath"
Write-Output "Checksums: $checksumPath"
Write-Output "Manifest: $manifestPath"
