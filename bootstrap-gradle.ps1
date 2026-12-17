$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$version = '8.13'
$base = "https://services.gradle.org/distributions/gradle-$version-bin.zip"
$dir = Join-Path $env:TEMP "ilmai-study-gradle-$version"
New-Item -ItemType Directory -Force -Path $dir | Out-Null
$archive = Join-Path $dir "gradle-$version-bin.zip"
if (-not (Test-Path $archive)) { Invoke-WebRequest -Uri $base -OutFile $archive }
$checksum = (Invoke-RestMethod "$base.sha256").ToString().Trim().ToLowerInvariant()
$actual = (Get-FileHash -Path $archive -Algorithm SHA256).Hash.ToLowerInvariant()
if ($checksum -notmatch '^[a-f0-9]{64}$' -or $checksum -ne $actual) { throw 'Gradle checksum verification failed. Delete the temporary download and try again.' }
$gradle = Join-Path $dir "gradle-$version/bin/gradle.bat"
if (-not (Test-Path $gradle)) { Expand-Archive -Path $archive -DestinationPath $dir -Force }
& $gradle wrapper --gradle-version $version --distribution-type bin --gradle-distribution-sha256-sum $checksum
if ($LASTEXITCODE -ne 0) { throw 'Gradle wrapper creation failed. Check JDK 17 and Android SDK configuration.' }
Write-Host 'Gradle wrapper created. Open this project in Android Studio.'
