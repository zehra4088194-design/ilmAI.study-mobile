param([switch]$Signed, [int]$VersionCode = 0, [switch]$BundleOnly, [string]$PlayOrigin = "", [string]$PlayFingerprint = "", [string]$UploadFingerprint = "", [string]$KeystorePath = "", [string]$KeyAlias = "", [string]$PasswordFile = "", [string]$RevenueCatPublicKey = "")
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
$jdks = @(
    $env:JAVA_HOME,
    (Join-Path $drive 'Android Studio\jbr'),
    (Join-Path $drive 'Android\Android Studio\jbr'),
    (Join-Path $env:ProgramFiles 'Android\Android Studio\jbr'),
    (Join-Path $env:ProgramFiles 'Eclipse Adoptium\jdk-17'),
    (Join-Path $env:ProgramFiles 'Eclipse Adoptium\jdk-21'),
    (Join-Path $env:ProgramFiles 'Microsoft\jdk-17'),
    (Join-Path $env:ProgramFiles 'Microsoft\jdk-21'),
    (Join-Path $env:LOCALAPPDATA 'Programs\Eclipse Adoptium\jdk-17')
)
$jdk = $jdks | Where-Object { $_ -and (Test-Path -LiteralPath "$_\bin\javac.exe") } | Select-Object -First 1
if (!$jdk) {
    $jdkRoot = Join-Path $cache 'temurin-17'
    $javac = Get-ChildItem -LiteralPath $jdkRoot -Filter 'javac.exe' -File -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($javac) { $jdk = Split-Path (Split-Path $javac.FullName -Parent) -Parent }
    else {
        $downloads = Join-Path $cache 'downloads'
        New-Item -ItemType Directory -Force -Path $downloads, $jdkRoot | Out-Null
        $url = 'https://api.adoptium.net/v3/binary/latest/17/ga/windows/x64/jdk/hotspot/normal/eclipse'
        $archive = Join-Path $downloads 'temurin-17-windows-x64.zip'
        Write-Host 'JDK 17 nahi mila. E drive par download kar raha hoon...'
        Invoke-WebRequest -Uri $url -OutFile $archive
        $checksumText = (Invoke-WebRequest -Uri ($url + '.sha256.txt')).Content.Trim()
        $expectedHash = ($checksumText -split '\s+')[0].ToLowerInvariant()
        if ($expectedHash -notmatch '^[a-f0-9]{64}$') { throw 'JDK checksum response invalid hai.' }
        $actualHash = (Get-FileHash -LiteralPath $archive -Algorithm SHA256).Hash.ToLowerInvariant()
        if ($actualHash -ne $expectedHash) {
            Remove-Item -LiteralPath $archive -Force
            throw 'JDK download checksum match nahi hua. Archive delete kar di gayi hai.'
        }
        Expand-Archive -LiteralPath $archive -DestinationPath $jdkRoot -Force
        Remove-Item -LiteralPath $archive -Force
        $javac = Get-ChildItem -LiteralPath $jdkRoot -Filter 'javac.exe' -File -Recurse | Select-Object -First 1
        if (!$javac) { throw 'Downloaded JDK mein javac.exe nahi mila.' }
        $jdk = Split-Path (Split-Path $javac.FullName -Parent) -Parent
    }
}
$env:JAVA_HOME = $jdk
$env:PATH = "$jdk\bin;$env:PATH"
Write-Host "Using JDK at $jdk"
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
function Normalize-StudyFingerprint([string]$Value, [string]$Label) {
    $normalized = $Value.Trim().ToUpperInvariant()
    if ($normalized -notmatch '^([0-9A-F]{2}:){31}[0-9A-F]{2}$') { throw "Invalid $Label SHA-256 fingerprint." }
    return $normalized
}
function Get-StudyCertificateFingerprint([string]$CertificateOutput) {
    $match = [regex]::Match($CertificateOutput, '(?m)^\s*SHA256:\s*([0-9A-Fa-f:]+)\s*$')
    if (!$match.Success) { throw 'Could not read certificate SHA-256 fingerprint.' }
    return Normalize-StudyFingerprint $match.Groups[1].Value 'signing certificate'
}
function Assert-StudyConsumptionOnlyGuard([string]$GuardUri) {
    if (!(Get-Command curl.exe -ErrorAction SilentlyContinue)) {
        throw 'Windows curl.exe is required to verify the Play consumption-only guard.'
    }
    $responseFile = [IO.Path]::GetTempFileName()
    try {
        # curl.exe does not treat a 403 as a transport failure unless --fail is
        # supplied. Read the status and complete body separately; PowerShell
        # 5.1's Invoke-WebRequest can discard error response bodies.
        # --disable must be first: ignore user curlrc options. No redirects.
        try {
            $httpStatus = (& curl.exe '--disable' '--silent' '--show-error' '--max-time' '20' '--max-redirs' '0' '--request' 'POST' '--header' 'Content-Type: application/json' '--data' '{}' '--output' $responseFile '--write-out' '%{http_code}' '--' $GuardUri | Out-String).Trim()
            if ($LASTEXITCODE -ne 0) { throw "curl.exe exited with code $LASTEXITCODE." }
        } catch {
            throw "Could not reach Play guard [$GuardUri]: $($_.Exception.GetBaseException().Message)"
        }
        if ($httpStatus -cne '403') {
            throw "Play guard [$GuardUri] returned HTTP $httpStatus instead of HTTP 403; no redirects followed. Check the configured consumption-only host."
        }
        $responseText = [IO.File]::ReadAllText($responseFile)
        if (!$responseText.TrimStart().StartsWith('{')) {
            throw "Play guard [$GuardUri] returned HTTP 403 without a JSON object. Check network or hosting configuration."
        }
        try {
            $result = ConvertFrom-Json -InputObject $responseText -ErrorAction Stop
        } catch {
            throw "Play guard [$GuardUri] returned HTTP 403 without valid JSON. Check network or hosting configuration."
        }
        if ($result -isnot [PSCustomObject] -or $result.status -isnot [string] -or $result.status -cne 'consumption_only') {
            throw "Play guard [$GuardUri] returned HTTP 403 but JSON status was not consumption_only. Check PLAY_CONSUMPTION_ONLY_HOSTS."
        }
        Write-Host "Play consumption-only guard verified: $GuardUri (HTTP 403)."
    } finally {
        Remove-Item -LiteralPath $responseFile -Force -ErrorAction SilentlyContinue
    }
}

function Read-StudyDpapiPassword([string]$FilePath) {
    if ($env:OS -ne 'Windows_NT') { throw 'DPAPI password files require Windows and the original Windows user.' }
    if (!(Test-Path -LiteralPath $FilePath -PathType Leaf)) { throw 'DPAPI password file not found.' }
    try {
        $encrypted = [IO.File]::ReadAllText((Resolve-Path -LiteralPath $FilePath).Path).Trim()
        if ($encrypted -notmatch '^[0-9a-fA-F]+$' -or ($encrypted.Length % 2) -ne 0) { throw 'Invalid DPAPI ciphertext.' }
        $secret = ConvertTo-SecureString -String $encrypted -ErrorAction Stop
        try {
            $password = [Net.NetworkCredential]::new('', $secret).Password
            if (!$password) { throw 'Empty password.' }
            return $password
        } finally { $secret.Dispose() }
    } catch {
        throw 'Could not read the DPAPI password file under this Windows user. Use the original user/computer or regenerate it locally with Read-Host -AsSecureString.'
    }
}

function Read-StudySecret([string]$Prompt) {
    $secret = Read-Host -Prompt $Prompt -AsSecureString
    try { return [Net.NetworkCredential]::new('', $secret).Password } finally { $secret.Dispose() }
}
function Resolve-StudyRevenueCatPublicKey([string]$ExplicitKey, [string]$EnvironmentKey) {
    $candidate = if ($ExplicitKey) { $ExplicitKey.Trim() } elseif ($EnvironmentKey) { $EnvironmentKey.Trim() } else { '' }
    if (($ExplicitKey -or $EnvironmentKey) -and $candidate -cnotmatch '^goog_[A-Za-z0-9_-]{8,128}$') {
        throw 'RevenueCat override must be the public Google Play SDK key for Study (goog_...). Never use a secret API key, Test Store key or the Online app key.'
    }
    return $candidate
}
$previousRevenueCatKey = [Environment]::GetEnvironmentVariable('STUDY_RC_PUBLIC_KEY','Process')
try {
    $options = @('--no-daemon','--no-configuration-cache',':app:testDebugUnitTest',':app:lintDebug')
    if ($Signed) {
        $selectedRevenueCatKey = Resolve-StudyRevenueCatPublicKey $RevenueCatPublicKey $previousRevenueCatKey
        if ($selectedRevenueCatKey) {
            $env:STUDY_RC_PUBLIC_KEY = $selectedRevenueCatKey
            Write-Host 'Using the explicitly supplied Study Google Play public SDK key (value hidden).'
        } else { Write-Host 'Using the existing Study app public SDK key. Only override it with the Study Android key from the shared RevenueCat project.' }
        if ($VersionCode -lt 1) { $VersionCode = [int](Read-Host 'Enter a version code higher than all previous Play builds') }
        if ($VersionCode -lt 1 -or $VersionCode -gt 2100000000) { throw 'Invalid version code.' }
        if (!$PlayOrigin) { $PlayOrigin = (Read-Host 'Play consumption-only origin (https://app.ilmai.study or https://play.ilmai.study)').Trim() }
        if ($PlayOrigin -cnotin @('https://app.ilmai.study','https://play.ilmai.study')) { throw 'Invalid Play origin. Configure a dedicated HTTPS host first.' }
        if (!$PlayFingerprint) { $PlayFingerprint = (Read-Host 'Public SHA-256 certificate fingerprint from Play App Signing').Trim() }
        $PlayFingerprint = Normalize-StudyFingerprint $PlayFingerprint 'Play App Signing certificate'
        if (!$UploadFingerprint) { $UploadFingerprint = (Read-Host 'Public SHA-256 fingerprint from Play Console Upload key certificate (not App signing key certificate)').Trim() }
        $UploadFingerprint = Normalize-StudyFingerprint $UploadFingerprint 'Play upload certificate'
        $health = Invoke-RestMethod -Uri ($PlayOrigin + '/api/health') -TimeoutSec 20 -MaximumRedirection 0
        if ($health.status -ne 'ok' -or $health.service -ne 'ilm-ai-web' -or $health.mobileApi -lt 2) { throw 'The Play host is not running the compatible Study backend. Redeploy the latest Study web main first.' }
        $links = Invoke-RestMethod -Uri ($PlayOrigin + '/.well-known/assetlinks.json') -TimeoutSec 20 -MaximumRedirection 0
        $match = @($links | Where-Object {
            $_.relation -contains 'delegate_permission/common.handle_all_urls' -and
            $_.target.namespace -eq 'android_app' -and $_.target.package_name -ceq 'study.ilmai.mobile' -and
            $_.target.sha256_cert_fingerprints -contains $PlayFingerprint
        })
        if ($match.Count -eq 0) { throw 'Play origin does not verify this package and certificate. Deploy Digital Asset Links first.' }
        foreach ($endpoint in @('/api/payments/create-session','/api/institution-plan-inquiry')) {
            Assert-StudyConsumptionOnlyGuard ($PlayOrigin + $endpoint)
        }
        $keyPath = $KeystorePath
        if (!$keyPath) { $keyPath = Read-Host 'Path to the existing upload keystore for study.ilmai.mobile' }
        $keyPath = $keyPath.Trim('"')
        if (!(Test-Path -LiteralPath $keyPath -PathType Leaf)) { throw 'Keystore file missing.' }
        $env:STUDY_KEYSTORE = (Resolve-Path -LiteralPath $keyPath).Path
        if (!$KeyAlias) { $KeyAlias = Read-Host 'Upload key alias' }
        $env:STUDY_ALIAS = $KeyAlias.Trim()
        if ($PasswordFile) {
            if ([IO.Path]::GetExtension($keyPath) -notin @('.p12','.pfx','.pkcs12')) {
                throw 'DPAPI password-file mode uses one password for PKCS12 store and key. Use interactive mode for distinct key passwords.'
            }
            $env:STUDY_STORE_PASSWORD = Read-StudyDpapiPassword $PasswordFile
            $env:STUDY_KEY_PASSWORD = $env:STUDY_STORE_PASSWORD
        } else {
            $env:STUDY_STORE_PASSWORD = Read-StudySecret 'Store password'
            $env:STUDY_KEY_PASSWORD = Read-StudySecret 'Key password (Enter for same password)'
            if (!$env:STUDY_KEY_PASSWORD) { $env:STUDY_KEY_PASSWORD = $env:STUDY_STORE_PASSWORD }
        }
        if (!$env:STUDY_ALIAS -or !$env:STUDY_STORE_PASSWORD) { throw 'Missing signing details.' }
        $keyInfo = (& keytool.exe '-J-Duser.language=en' '-J-Duser.country=US' -list -v -keystore $env:STUDY_KEYSTORE -alias $env:STUDY_ALIAS '-storepass:env' STUDY_STORE_PASSWORD | Out-String)
        if ($LASTEXITCODE -ne 0) { throw 'Could not open the existing upload key. Check the keystore path, alias and store password; use the existing DPAPI password file if available. No signing key was changed.' }
        if ((Get-StudyCertificateFingerprint $keyInfo) -cne $UploadFingerprint) { throw 'This keystore alias does not match the public Upload key certificate in Play Console. Use the existing upload key.' }
        $options += @("-PstudyVersionCode=$VersionCode","-PstudyPlayOrigin=$PlayOrigin",':app:bundleRelease')
        if (!$BundleOnly) { $options += ':app:assembleRelease' }
    } else {
        if ($RevenueCatPublicKey) { throw 'RevenueCatPublicKey is only for signed production builds; debug Test Store has a separate configuration.' }
        $options += ':app:assembleDebug'
    }
    & .\gradlew.bat @options
    if ($LASTEXITCODE -ne 0) { throw 'Gradle checks or build failed.' }
    if ($Signed) {
        $bundle = 'app\build\outputs\bundle\release\app-release.aab'
        $check = (& jarsigner.exe '-J-Duser.language=en' '-J-Duser.country=US' -verify $bundle | Out-String)
        if ($LASTEXITCODE -ne 0 -or $check -notmatch 'jar verified\.') { throw 'Could not verify bundle signature.' }
        $bundleInfo = (& keytool.exe '-J-Duser.language=en' '-J-Duser.country=US' -printcert -jarfile $bundle | Out-String)
        if ($LASTEXITCODE -ne 0 -or (Get-StudyCertificateFingerprint $bundleInfo) -cne $UploadFingerprint) { throw 'Signed bundle certificate does not match the Play Console upload key.' }
        $outputFolder = Join-Path $PSScriptRoot 'SIGNED-AAB'
        New-Item -ItemType Directory -Force -Path $outputFolder | Out-Null
        $outputFile = Join-Path $outputFolder ("ilmAI-Study-v{0}-signed.aab" -f $VersionCode)
        Copy-Item -LiteralPath $bundle -Destination $outputFile -Force
        Write-Host "Signed AAB ready at $outputFile"
        if ($BundleOnly) { Invoke-Item -LiteralPath $outputFolder }
        if (!$BundleOnly) { Write-Host 'Release APK in app\build\outputs\apk\release.' }
    } else { Write-Host 'Debug APK in app\build\outputs\apk\debug\app-debug.apk' }
} finally {
    [Environment]::SetEnvironmentVariable('STUDY_RC_PUBLIC_KEY',$previousRevenueCatKey,'Process')
    foreach ($name in @('STUDY_STORE_PASSWORD','STUDY_KEY_PASSWORD','STUDY_ALIAS','STUDY_KEYSTORE')) {
        [Environment]::SetEnvironmentVariable($name,$null,'Process')
    }
}
