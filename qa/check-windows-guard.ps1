# Exercise the production Play guard implementation in real Windows PowerShell 5.1
# against a local HTTP server; all mocked requests are harmless POST {}.
$ErrorActionPreference = 'Stop'
if ($PSVersionTable.PSVersion.Major -ne 5 -or $PSVersionTable.PSEdition -ne 'Desktop') {
    throw 'Run using Windows PowerShell 5.1.'
}
$tokens = $errors = $null
$ast = [System.Management.Automation.Language.Parser]::ParseFile(
    (Join-Path $PSScriptRoot '..\build-study.ps1'), [ref]$tokens, [ref]$errors)
if ($errors.Count) { throw ($errors | Out-String) }
$function = $ast.Find({
    param($n)
    $n -is [System.Management.Automation.Language.FunctionDefinitionAst] -and
        $n.Name -ceq 'Assert-StudyConsumptionOnlyGuard'
}, $true)
if (!$function) { throw 'Production guard function not found.' }
. ([scriptblock]::Create($function.Extent.Text))
$tmp = Join-Path $env:RUNNER_TEMP ("study-guard-" + [Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tmp | Out-Null
$server = $null
try {
    $portFile = Join-Path $tmp 'port.txt'
    $fixture = Join-Path $PSScriptRoot 'study-guard-fixture.py'
    $python = (Get-Command python.exe -ErrorAction Stop).Source
    $server = Start-Process -FilePath $python -ArgumentList @('-u',('"' + $fixture + '"'),('"' + $portFile + '"')) -PassThru -WindowStyle Hidden
    for ($i=0; $i -lt 100 -and !(Test-Path -LiteralPath $portFile); $i++) {
        if ($server.HasExited) { throw 'Guard fixture exited before readiness.' }
        Start-Sleep -Milliseconds 100
    }
    if (!(Test-Path -LiteralPath $portFile)) { throw 'Guard fixture did not start.' }
    $port = (Get-Content -LiteralPath $portFile -Raw).Trim()
    $origin = "http://127.0.0.1:$port"
    Assert-StudyConsumptionOnlyGuard ($origin + '/ok')
    $cases = @{
        '/redirect' = 'HTTP 302'
        '/http-200' = 'HTTP 200'
        '/http-401' = 'HTTP 401'
        '/wrong-status' = 'status was not consumption_only'
        '/wrong-case' = 'status was not consumption_only'
        '/wrong-field' = 'status was not consumption_only'
        '/invalid-json' = 'without valid JSON'
        '/array' = 'without a JSON object'
        '/html' = 'without a JSON object'
        '/empty' = 'without a JSON object'
    }
    foreach ($path in $cases.Keys) {
        $failure = $null
        try { Assert-StudyConsumptionOnlyGuard ($origin + $path) }
        catch { $failure = $_.Exception.Message }
        if (!$failure -or !$failure.Contains($cases[$path])) {
            throw "Guard did not fail closed with the expected diagnostic for [$path]: $failure"
        }
    }
    Write-Host 'Windows PowerShell 5.1: exact HTTP 403/JSON guard accepted; all 10 invalid responses were rejected.'
} finally {
    if ($server -and !$server.HasExited) { Stop-Process -Id $server.Id -Force }
    Remove-Item -LiteralPath $tmp -Force -Recurse
}
