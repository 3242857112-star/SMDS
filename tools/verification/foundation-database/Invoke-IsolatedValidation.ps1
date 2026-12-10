[CmdletBinding()]
param(
    [Parameter(Mandatory=$true)][string]$ApprovalId,
    [Parameter(Mandatory=$true)][string]$JdkHome,
    [Parameter(Mandatory=$true)][string]$MavenHome,
    [Parameter(Mandatory=$true)][string]$MavenRepository
)
$ErrorActionPreference = 'Stop'
if ($ApprovalId -cne 'SMDS-FOUNDATION-DB-20261205') { throw 'Explicit reviewed approval is required.' }
$root = (Resolve-Path (Join-Path $PSScriptRoot '../../..')).ProviderPath
$jdk = (Resolve-Path -LiteralPath $JdkHome).ProviderPath
$maven = Join-Path (Resolve-Path -LiteralPath $MavenHome).ProviderPath 'bin/mvn.cmd'
$cache = (Resolve-Path -LiteralPath $MavenRepository).ProviderPath
foreach ($value in @($jdk,$maven,$cache)) { if ($value -match '["&|<>^%\r\n]') { throw 'Unsupported shell metacharacter in tool path.' } }
if (!(Test-Path -LiteralPath $maven) -or !(Test-Path (Join-Path $jdk 'bin/java.exe'))) { throw 'Use existing Maven3.9.6 and JDK17; no automatic installation.' }
function Read-Private([string]$Prompt) {
    $secure = Read-Host $Prompt -AsSecureString
    $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try { return [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr) }
}
$b = Read-Private 'B account password (do not enter any formal database password)'
$c = Read-Private 'C account password (different from B and Setup)'
if ($b -ceq $c) { throw 'B and C must have distinct secrets.' }
$runId = [Guid]::NewGuid().ToString()
$directory = Join-Path $root ('backend/target/foundation-database-validation/' + $runId)
[IO.Directory]::CreateDirectory($directory) | Out-Null
try {
    foreach ($phase in @('B','C','A')) {
        $psi = New-Object Diagnostics.ProcessStartInfo
        $psi.FileName = Join-Path ([Environment]::GetFolderPath('System')) 'cmd.exe'
        $reportDirectory = 'target/foundation-database-validation/' + $runId + '/' + $phase + '-reports'
        $real = if ($phase -eq 'A') { 'false' } else { 'true' }
        $psi.Arguments = '/d /s /c ""' + $maven + '" -o "-Dmaven.repo.local=' + $cache + '" -Pisolated-it -Dsmds.it.phase=' + $phase + ' -Dsmds.it.real-authorized=' + $real + ' -Dfoundation.it.reportDirectory=' + $reportDirectory + ' --no-transfer-progress verify"'
        $psi.WorkingDirectory = Join-Path $root 'backend'
        $psi.UseShellExecute = $false
        $psi.CreateNoWindow = $true
        $psi.RedirectStandardOutput = $true
        $psi.RedirectStandardError = $true
        foreach ($key in @($psi.EnvironmentVariables.Keys)) { if ($key -match '^(DB_|TEST_DB_|SPRING_|CONTEXT_|MAVEN_ARGS$)') { $psi.EnvironmentVariables.Remove($key) } }
        $psi.EnvironmentVariables['JAVA_HOME'] = $jdk
        if ($phase -ne 'A') {
            $psi.EnvironmentVariables['TEST_DB_HOST'] = '127.0.0.1'
            $psi.EnvironmentVariables['TEST_DB_PORT'] = '3306'
            $psi.EnvironmentVariables['TEST_DB_NAME'] = 'smds_test_member5_foundation_it'
            $psi.EnvironmentVariables['TEST_DB_USERNAME'] = if ($phase -eq 'B') { 'smds_it_member5_b' } else { 'smds_it_member5_c' }
            $psi.EnvironmentVariables['TEST_DB_PASSWORD'] = if ($phase -eq 'B') { $b } else { $c }
            $psi.EnvironmentVariables['TEST_DB_APPROVAL_ID'] = $ApprovalId
            $psi.EnvironmentVariables['TEST_DB_RUN_ID'] = $runId
        }
        $process = New-Object Diagnostics.Process
        $process.StartInfo = $psi
        [void]$process.Start()
        $stdout = $process.StandardOutput.ReadToEndAsync()
        $stderr = $process.StandardError.ReadToEndAsync()
        $process.WaitForExit()
        $text = $stdout.Result + [Environment]::NewLine + $stderr.Result
        foreach ($secret in @($b,$c)) { if ($secret) { $text = $text.Replace($secret, '[REDACTED]') } }
        [IO.File]::WriteAllText((Join-Path $directory ('maven-' + $phase + '.log')), $text, (New-Object Text.UTF8Encoding($false)))
        if ($process.ExitCode -ne 0) { throw ('Stage ' + $phase + ' failed. Stop; preserve bounded runId evidence: ' + $runId) }
    }
    Write-Output ('Approved B/C validation and A regression completed. RunId: ' + $runId)
} finally { $b = $null; $c = $null }
