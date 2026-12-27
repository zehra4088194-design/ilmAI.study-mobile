# This test runs the exact certificate commands from the production Windows
# builder with a throwaway signing key and ZIP/JAR, never a Play upload key.
$ErrorActionPreference = 'Stop'
if ($PSVersionTable.PSVersion.Major -ne 5 -or $PSVersionTable.PSEdition -ne 'Desktop') {
    throw 'Run using Windows PowerShell 5.1, matching build-study.bat.'
}
$tokens = $errors = $null
$ast = [System.Management.Automation.Language.Parser]::ParseFile(
    (Join-Path $PSScriptRoot '..\build-study.ps1'), [ref]$tokens, [ref]$errors)
if ($errors.Count) { throw ($errors | Out-String) }
$dpapiFunction = $ast.Find({
    param($n)
    $n -is [System.Management.Automation.Language.FunctionDefinitionAst] -and
        $n.Name -ceq 'Read-StudyDpapiPassword'
}, $true)
if (!$dpapiFunction) { throw 'Production DPAPI reader not found.' }
. ([scriptblock]::Create($dpapiFunction.Extent.Text))
$revenueCatFunction = $ast.Find({
    param($n)
    $n -is [System.Management.Automation.Language.FunctionDefinitionAst] -and
        $n.Name -ceq 'Resolve-StudyRevenueCatPublicKey'
}, $true)
if (!$revenueCatFunction) { throw 'Production RevenueCat override resolver not found.' }
. ([scriptblock]::Create($revenueCatFunction.Extent.Text))
if ((Resolve-StudyRevenueCatPublicKey '' '') -cne '') { throw 'No override must preserve the built-in Study key.' }
if ((Resolve-StudyRevenueCatPublicKey '' 'goog_ciStudyFixture123') -cne 'goog_ciStudyFixture123') { throw 'Environment override lost.' }
if ((Resolve-StudyRevenueCatPublicKey 'goog_ciExplicitStudy456' 'goog_ciStudyFixture123') -cne 'goog_ciExplicitStudy456') { throw 'Explicit override did not take precedence.' }
foreach ($invalid in @('test_ciFixture','sk_ciFixture','goog_','GOOG_ciFixture123','bad"value',' ')) {
    $rejected = $false
    try { $discard = Resolve-StudyRevenueCatPublicKey $invalid '' } catch { $rejected = $true }
    if (!$rejected) { throw 'Invalid public-key override accepted.' }
}
Write-Host 'Windows: Study public SDK key override precedence and rejection checks passed.'
$commands = @($ast.FindAll({
    param($n)
    $n -is [System.Management.Automation.Language.CommandAst] -and
        $n.GetCommandName() -in @('keytool.exe','jarsigner.exe')
}, $true))
if ($commands.Count -ne 3) { throw "Expected three certificate invocations, found $($commands.Count)." }
$expectedTools = @('keytool.exe','jarsigner.exe','keytool.exe')
for ($i = 0; $i -lt $commands.Count; $i++) {
    $command = $commands[$i]
    if ($command.GetCommandName() -cne $expectedTools[$i]) { throw 'Unexpected certificate command.' }
    foreach ($j in @(1,2)) {
        $arg = $command.CommandElements[$j]
        if ($arg -isnot [System.Management.Automation.Language.StringConstantExpressionAst] -or
            $arg.StringConstantType -ne [System.Management.Automation.Language.StringConstantType]::SingleQuoted) {
            throw 'JVM flags must be quoted literal arguments on Windows PowerShell.'
        }
    }
    if ($command.CommandElements[1].Value -cne '-J-Duser.language=en' -or
        $command.CommandElements[2].Value -cne '-J-Duser.country=US') { throw 'Wrong JVM locale arguments.' }
}

$tmp = Join-Path $env:RUNNER_TEMP ("study-windows-signature-" + [Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tmp | Out-Null
try {
    $env:STUDY_KEYSTORE = Join-Path $tmp 'ci-upload.p12'
    $env:STUDY_ALIAS = 'ci-upload'
    $passwordFile = Join-Path $tmp 'fixture.dpapi'
    $dummySecure = ConvertTo-SecureString ('ci-only-' + [Guid]::NewGuid().ToString('N')) -AsPlainText -Force
    try { ConvertFrom-SecureString $dummySecure | Set-Content -LiteralPath $passwordFile -Encoding ascii } finally { $dummySecure.Dispose() }
    $env:STUDY_STORE_PASSWORD = Read-StudyDpapiPassword $passwordFile
    Set-Content -LiteralPath (Join-Path $tmp 'plaintext.txt') -Value 'invalid plaintext fixture' -Encoding ascii
    $rejected = $false
    try { $discard = Read-StudyDpapiPassword (Join-Path $tmp 'plaintext.txt') } catch { $rejected = $true }
    if (!$rejected) { throw 'Plaintext password file unexpectedly accepted.' }
    $env:STUDY_KEY_PASSWORD = $env:STUDY_STORE_PASSWORD
    $bundle = Join-Path $tmp 'fixture.jar'
    & keytool.exe '-J-Duser.language=en' '-J-Duser.country=US' -genkeypair -keystore $env:STUDY_KEYSTORE -storetype PKCS12 '-storepass:env' STUDY_STORE_PASSWORD '-keypass:env' STUDY_KEY_PASSWORD -alias $env:STUDY_ALIAS -keyalg RSA -keysize 2048 -validity 2 -dname 'CN=Study Windows CI only'
    if ($LASTEXITCODE -ne 0) { throw 'Fixture key generation failed.' }
    Set-Content -LiteralPath (Join-Path $tmp 'fixture.txt') -Value 'Study CI fixture' -Encoding ascii
    & jar.exe cf $bundle -C $tmp fixture.txt
    if ($LASTEXITCODE -ne 0) { throw 'Fixture archive creation failed.' }
    & jarsigner.exe '-J-Duser.language=en' '-J-Duser.country=US' -keystore $env:STUDY_KEYSTORE '-storepass:env' STUDY_STORE_PASSWORD '-keypass:env' STUDY_KEY_PASSWORD $bundle $env:STUDY_ALIAS
    if ($LASTEXITCODE -ne 0) { throw 'Fixture archive signing failed.' }
    $results = @()
    foreach ($command in $commands) {
        # Execute the original, exact source command, not a duplicated approximation.
        $output = (& ([scriptblock]::Create($command.Extent.Text)) | Out-String)
        if ($LASTEXITCODE -ne 0) { throw "$($command.GetCommandName()) builder invocation failed." }
        $results += $output
    }
    if ($results[1] -notmatch 'jar verified\.') { throw 'Archive signature verification failed.' }
    $pattern = '(?m)^\s*SHA256:\s*([0-9A-Fa-f:]+)\s*$'
    $selected = [regex]::Match($results[0],$pattern)
    $signed = [regex]::Match($results[2],$pattern)
    if (!$selected.Success -or !$signed.Success -or $selected.Groups[1].Value -cne $signed.Groups[1].Value) {
        throw 'Signing key and archive fingerprints do not match.'
    }
    Write-Host 'Windows PowerShell 5.1: DPAPI credential decoded, plaintext rejected and all three actual production signing commands passed.'
} finally {
    foreach ($name in @('STUDY_STORE_PASSWORD','STUDY_KEY_PASSWORD','STUDY_ALIAS','STUDY_KEYSTORE')) {
        [Environment]::SetEnvironmentVariable($name,$null,'Process')
    }
    Remove-Item -LiteralPath $tmp -Force -Recurse
}
