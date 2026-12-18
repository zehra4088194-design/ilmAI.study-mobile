param([switch]$Signed, [int]$VersionCode = 0)
$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot
$cache = Join-Path $PSScriptRoot '.local-build'
$env:GRADLE_USER_HOME = Join-Path $cache 'gradle'
$env:ANDROID_USER_HOME = Join-Path $cache 'android'
$env:TEMP = Join-Path $cache 'temp'
$env:TMP = $env:TEMP
@($env:GRADLE_USER_HOME,$env:ANDROID_USER_HOME,$env:TEMP) | ForEach-Object { New-Item -ItemType Directory -Force -Path $_ | Out-Null }
$env:JAVA_TOOL_OPTIONS = ($env:JAVA_TOOL_OPTIONS + ' "-Djava.io.tmpdir=' + $env:TEMP + '" "-Duser.home=' + $cache + '"').Trim()
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
$drive = [IO.Path]::GetPathRoot($PSScriptRoot)
function Test-StudyJdk([string]$Candidate) {
    if (!$Candidate -or !(Test-Path -LiteralPath "$Candidate\bin\javac.exe" -PathType Leaf) -or
        !(Test-Path -LiteralPath "$Candidate\bin\jarsigner.exe" -PathType Leaf) -or
        !(Test-Path -LiteralPath "$Candidate\release" -PathType Leaf)) { return $false }
    return [bool](Select-String -LiteralPath "$Candidate\release" -Pattern '^JAVA_VERSION="(17|21)(\.|")' -Quiet)
}
$jdks = @(
    $env:JAVA_HOME,
    (Join-Path $drive 'Wondershare\Android-studio\jbr'),
    (Join-Path $drive 'Android Studio\jbr'),
    (Join-Path $drive 'Android\Android Studio\jbr'),
    (Join-Path $env:ProgramFiles 'Android\Android Studio\jbr'),
    (Join-Path $env:ProgramFiles 'Eclipse Adoptium\jdk-17'),
    (Join-Path $env:ProgramFiles 'Eclipse Adoptium\jdk-21'),
    (Join-Path $env:ProgramFiles 'Microsoft\jdk-17'),
    (Join-Path $env:ProgramFiles 'Microsoft\jdk-21'),
    (Join-Path $env:LOCALAPPDATA 'Programs\Eclipse Adoptium\jdk-17')
)
$jdkRoot = Join-Path $cache 'temurin-17'
foreach ($base in @($jdkRoot, (Join-Path $env:ProgramFiles 'Eclipse Adoptium'),
    (Join-Path $env:ProgramFiles 'Microsoft'), (Join-Path $env:ProgramFiles 'Java'),
    (Join-Path $env:LOCALAPPDATA 'Programs\Eclipse Adoptium'))) {
    $jdks += @(Get-ChildItem -LiteralPath $base -Directory -Filter 'jdk*' -ErrorAction SilentlyContinue | ForEach-Object { $_.FullName })
}
$jdk = $jdks | Where-Object { Test-StudyJdk $_ } | Select-Object -First 1
if (!$jdk) {
    $downloads = Join-Path $cache 'downloads'
    New-Item -ItemType Directory -Force -Path $downloads, $jdkRoot | Out-Null
    # The pinned SHA-256 belongs to the exact archive in the Temurin release manifest.
    $url = 'https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.21.1%2B2/OpenJDK17U-jdk_x64_windows_hotspot_17.0.21.1_2.zip'
    $expectedHash = 'eafba0944f777abdc74d5aad16049c9b5a1275b6ce99e2939ba9f7f3e6f08c87'
    $archive = Join-Path $downloads 'temurin-17-windows-x64.zip'
    Write-Host "Downloading Temurin 17 into $downloads ..."
    Invoke-WebRequest -UseBasicParsing -Uri $url -OutFile $archive
    $actualHash = (Get-FileHash -LiteralPath $archive -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($actualHash -ne $expectedHash) {
        Remove-Item -LiteralPath $archive -Force
        throw 'JDK checksum mismatch. The archive was deleted. Please retry.'
    }
    Expand-Archive -LiteralPath $archive -DestinationPath $jdkRoot -Force
    Remove-Item -LiteralPath $archive -Force
    $jdk = Join-Path $jdkRoot 'jdk-17.0.21.1+2'
    if (!(Test-StudyJdk $jdk)) { throw 'Temurin setup incomplete. Check JAVA_HOME.' }
}
$env:JAVA_HOME = $jdk
$env:PATH = "$jdk\bin;$env:PATH"
Write-Host "Using JDK at $jdk"
if (!(Test-Path -LiteralPath 'local.properties')) {
    $candidates = @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT, (Join-Path $drive 'Wondershare\Android-studio'), (Join-Path $drive 'Android\Sdk'), (Join-Path $drive 'Android\android-sdk'), (Join-Path $env:LOCALAPPDATA 'Android\Sdk'))
    $sdk = $candidates | Where-Object { $_ -and (Test-Path -LiteralPath "$_\platforms\android-36\android.jar") } | Select-Object -First 1
    if (!$sdk) { throw 'Android SDK Platform 36 is required. Set ANDROID_HOME or install the SDK under E:\Android\Sdk.' }
    $env:ANDROID_HOME = $sdk
    $env:ANDROID_SDK_ROOT = $sdk
}
foreach ($lesson in @('plants','plants-runtime','space-exploration')) {
    if (!(Test-Path -LiteralPath "lessons\$lesson.zip")) { throw "Missing lesson archive for $lesson. Extract the complete project first." }
}
if (!(Test-Path 'gradlew.bat') -or !(Test-Path 'gradle\wrapper\gradle-wrapper.jar')) { & .\bootstrap-gradle.ps1 }
function Read-StudySecret([string]$Prompt) {
    $secret = Read-Host -Prompt $Prompt -AsSecureString
    try { return [Net.NetworkCredential]::new('', $secret).Password } finally { $secret.Dispose() }
}
try {
    $options = @('--no-daemon','--no-configuration-cache',':app:testDebugUnitTest',':app:lintDebug')
    if ($Signed) {
        if ($VersionCode -lt 1) { $VersionCode = [int](Read-Host 'Enter a version code higher than all previous Play builds') }
        if ($VersionCode -lt 1 -or $VersionCode -gt 2100000000) { throw 'Invalid version code.' }
        $keyPath = (Read-Host 'Path to the existing upload keystore for study.ilmai.mobile').Trim('"')
        if (!(Test-Path -LiteralPath $keyPath -PathType Leaf)) { throw 'Keystore file missing.' }
        $env:STUDY_KEYSTORE = (Resolve-Path -LiteralPath $keyPath).Path
        $env:STUDY_ALIAS = Read-Host 'Upload key alias'
        $env:STUDY_STORE_PASSWORD = Read-StudySecret 'Store password'
        $env:STUDY_KEY_PASSWORD = Read-StudySecret 'Key password (Enter for same password)'
        if (!$env:STUDY_KEY_PASSWORD) { $env:STUDY_KEY_PASSWORD = $env:STUDY_STORE_PASSWORD }
        if (!$env:STUDY_ALIAS -or !$env:STUDY_STORE_PASSWORD) { throw 'Missing signing details.' }
        $options += @("-PstudyVersionCode=$VersionCode",':app:bundleRelease',':app:assembleRelease')
    } else { $options += ':app:assembleDebug' }
    & .\gradlew.bat @options
    if ($LASTEXITCODE -ne 0) { throw 'Gradle checks or build failed.' }
    if ($Signed) {
        $bundle = 'app\build\outputs\bundle\release\app-release.aab'
        $check = (& jarsigner.exe -J-Duser.language=en -J-Duser.country=US -verify $bundle | Out-String)
        if ($LASTEXITCODE -ne 0 -or $check -notmatch 'jar verified\.') { throw 'Could not verify bundle signature.' }
        Write-Host "Signed bundle verified locally: $((Resolve-Path -LiteralPath $bundle).Path)"
        Write-Host 'Release APK in app\build\outputs\apk\release. No upload was performed.'
    } else { Write-Host 'Debug APK in app\build\outputs\apk\debug\app-debug.apk' }
} finally {
    foreach ($name in @('STUDY_STORE_PASSWORD','STUDY_KEY_PASSWORD','STUDY_ALIAS','STUDY_KEYSTORE')) {
        [Environment]::SetEnvironmentVariable($name,$null,'Process')
    }
}
