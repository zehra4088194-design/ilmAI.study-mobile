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
$drive = [IO.Path]::GetPathRoot($PSScriptRoot)
$jdks = @($env:JAVA_HOME, (Join-Path $drive 'Android Studio\jbr'), (Join-Path $env:ProgramFiles 'Android\Android Studio\jbr'))
$jdk = $jdks | Where-Object { $_ -and (Test-Path -LiteralPath "$_\bin\javac.exe") } | Select-Object -First 1
if ($jdk) { $env:JAVA_HOME = $jdk; $env:PATH = "$jdk\bin;$env:PATH" }
if (!(Get-Command javac.exe -ErrorAction SilentlyContinue)) { throw 'Select a compatible JDK (17 or 21) with JAVA_HOME.' }
if (!(Test-Path -LiteralPath 'local.properties')) {
    $candidates = @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT, (Join-Path $drive 'Android\Sdk'), (Join-Path $drive 'Android\android-sdk'), (Join-Path $env:LOCALAPPDATA 'Android\Sdk'))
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
        Write-Host "Signed bundle verified locally: $bundle"
        Write-Host 'Release APK in app\build\outputs\apk\release. No upload was performed.'
    } else { Write-Host 'Debug APK in app\build\outputs\apk\debug\app-debug.apk' }
} finally {
    foreach ($name in @('STUDY_STORE_PASSWORD','STUDY_KEY_PASSWORD','STUDY_ALIAS','STUDY_KEYSTORE')) {
        [Environment]::SetEnvironmentVariable($name,$null,'Process')
    }
}
