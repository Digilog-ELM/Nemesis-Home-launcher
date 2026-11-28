#Requires -Version 5.1
# Downloads the build tools that scripts\build.ps1 expects into Gen5WLauncher\.build-tools\
#   - Eclipse Temurin JDK 11.0.21+9 (Windows x64)
#   - Android SDK platform 28 (android.jar) and build-tools 28.0.3
# Nothing is installed system-wide; delete .build-tools\ to remove everything.
$ErrorActionPreference = "Stop"
$ProgressPreference = "SilentlyContinue"
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$Root  = Split-Path -Parent $PSScriptRoot
$Tools = Join-Path $Root ".build-tools"
$Dl    = Join-Path $Tools "_downloads"
New-Item -ItemType Directory -Force -Path $Tools, $Dl | Out-Null

$JdkUrl        = "https://github.com/adoptium/temurin11-binaries/releases/download/jdk-11.0.21%2B9/OpenJDK11U-jdk_x64_windows_hotspot_11.0.21_9.zip"
$PlatformUrl   = "https://dl.google.com/android/repository/platform-28_r06.zip"
$BuildToolsUrl = "https://dl.google.com/android/repository/build-tools_r28.0.3-windows.zip"

$JdkDest        = Join-Path $Tools "jdk\jdk-11.0.21+9"
$PlatformDest   = Join-Path $Tools "android-sdk\platforms\android-28"
$BuildToolsDest = Join-Path $Tools "android-sdk\build-tools\28.0.3"

Write-Host ""
Write-Host "The Android SDK platform and build-tools are provided by Google under the"
Write-Host "Android Software Development Kit License Agreement:"
Write-Host "  https://developer.android.com/studio/terms"
$answer = Read-Host "Do you accept that license? (y/n)"
if ($answer -ne "y") { throw "License not accepted. Nothing was downloaded." }

function Get-File([string]$Url, [string]$Out) {
    if (Test-Path $Out) { Write-Host "  using downloaded $([IO.Path]::GetFileName($Out))"; return }
    Write-Host "  downloading $Url"
    $part = "$Out.part"
    if (Test-Path $part) { Remove-Item -Force $part }
    Invoke-WebRequest -Uri $Url -OutFile $part -UseBasicParsing
    Move-Item $part $Out
}

# Extract $Zip, find $Marker inside it, and move the folder $Up levels above the marker to $Dest.
function Install-FromZip([string]$Zip, [string]$Marker, [int]$Up, [string]$Dest) {
    $tmp = Join-Path $Dl ("x_" + [IO.Path]::GetFileNameWithoutExtension($Zip))
    if (Test-Path $tmp) { Remove-Item -Recurse -Force $tmp }
    Expand-Archive -Path $Zip -DestinationPath $tmp -Force
    $hit = Get-ChildItem -Path $tmp -Recurse -Filter $Marker | Select-Object -First 1
    if (-not $hit) { throw "$Marker not found inside $Zip" }
    $src = $hit.Directory
    for ($i = 0; $i -lt $Up; $i++) { $src = $src.Parent }
    $parent = Split-Path -Parent $Dest
    New-Item -ItemType Directory -Force -Path $parent | Out-Null
    if (Test-Path $Dest) { Remove-Item -Recurse -Force $Dest }
    Move-Item $src.FullName $Dest
    Remove-Item -Recurse -Force $tmp
}

Write-Host "[1/3] JDK 11"
if (Test-Path (Join-Path $JdkDest "bin\javac.exe")) { Write-Host "  already installed" } else {
    $z = Join-Path $Dl "jdk11.zip"; Get-File $JdkUrl $z
    Install-FromZip $z "javac.exe" 1 $JdkDest
}

Write-Host "[2/3] Android platform 28"
if (Test-Path (Join-Path $PlatformDest "android.jar")) { Write-Host "  already installed" } else {
    $z = Join-Path $Dl "platform-28.zip"; Get-File $PlatformUrl $z
    Install-FromZip $z "android.jar" 0 $PlatformDest
}

Write-Host "[3/3] Android build-tools 28.0.3"
if (Test-Path (Join-Path $BuildToolsDest "aapt.exe")) { Write-Host "  already installed" } else {
    $z = Join-Path $Dl "build-tools-28.0.3.zip"; Get-File $BuildToolsUrl $z
    Install-FromZip $z "aapt.exe" 0 $BuildToolsDest
}

$need = @(
    (Join-Path $JdkDest "bin\javac.exe"),
    (Join-Path $PlatformDest "android.jar"),
    (Join-Path $BuildToolsDest "aapt.exe"),
    (Join-Path $BuildToolsDest "zipalign.exe"),
    (Join-Path $BuildToolsDest "lib\d8.jar"),
    (Join-Path $BuildToolsDest "lib\apksigner.jar")
)
$missing = $need | Where-Object { -not (Test-Path $_) }
if ($missing) { throw "Setup incomplete, missing:`n  $($missing -join "`n  ")" }
Write-Host ""
Write-Host "SETUP OK - build tools are in $Tools" -ForegroundColor Green
