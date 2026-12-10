[CmdletBinding()]
param(
    [Parameter(Mandatory=$true)][string]$ApprovalId,
    [Parameter(Mandatory=$true)][string]$JdkHome,
    [Parameter(Mandatory=$true)][string]$MavenHome,
    [Parameter(Mandatory=$true)][string]$MavenRepository
)
$ErrorActionPreference = 'Stop'
if ($ApprovalId -cne 'SMDS-FOUNDATION-AUTH-IT') { throw 'This phase requires explicit authentication database approval.' }
$root = (Resolve-Path (Join-Path $PSScriptRoot '../../..')).ProviderPath
$mvn = Join-Path (Resolve-Path -LiteralPath $MavenHome).ProviderPath 'bin/mvn.cmd'
$jdk = (Resolve-Path -LiteralPath $JdkHome).ProviderPath
$cache = (Resolve-Path -LiteralPath $MavenRepository).ProviderPath
foreach ($path in @($mvn,$jdk,$cache)) {
    if ($path -match '["&|<>^%\r\n]') { throw 'Unsupported shell metacharacter in tool path.' }
}
function Read-Private([string]$Prompt) {
    $secure = Read-Host $Prompt -AsSecureString
    $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try { [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr) }
}
$reader = Read-Private 'Dedicated authentication database account password'
$fixture = Read-Private 'Dedicated fixture mutation account password'
$synthetic = Read-Private 'Ephemeral synthetic login password used to seed the four BCrypt hashes'
if ([string]::IsNullOrEmpty($synthetic) -or $synthetic.Length -gt 71 -or
    $reader -notmatch '^[A-Za-z0-9_-]{6,128}$' -or $fixture -notmatch '^[A-Za-z0-9_-]{6,128}$' -or
    $reader -ceq $fixture -or $reader -ceq $synthetic -or $fixture -ceq $synthetic) {
    throw 'Use distinct isolated credentials in the reviewed format.'
}
$run = [guid]::NewGuid().ToString()
$relative = 'target/foundation-database-validation/auth-' + $run
$logDirectory = Join-Path (Join-Path $root 'backend') $relative
[IO.Directory]::CreateDirectory($logDirectory) | Out-Null
$process = New-Object Diagnostics.ProcessStartInfo
$process.FileName = Join-Path ([Environment]::GetFolderPath('System')) 'cmd.exe'
$process.Arguments = '/d /s /c ""' + $mvn + '" -o --no-transfer-progress "-Dmaven.repo.local=' + $cache + '" -Pisolated-it -Dsmds.it.phase=AUTH -Dsmds.it.real-authorized=true -Dfoundation.it.reportDirectory=' + $relative + '/reports verify"'
$process.WorkingDirectory = Join-Path $root 'backend'
$process.UseShellExecute = $false
$process.CreateNoWindow = $true
$process.RedirectStandardOutput = $true
$process.RedirectStandardError = $true
foreach ($key in @($process.EnvironmentVariables.Keys)) {
    if ($key -match '^(DB_|TEST_DB_|TEST_AUTH_|SPRING_|CONTEXT_|MAVEN_ARGS$)') { $process.EnvironmentVariables.Remove($key) }
}
$process.EnvironmentVariables['JAVA_HOME'] = $jdk
$process.EnvironmentVariables['TEST_DB_APPROVAL_ID'] = $ApprovalId
$process.EnvironmentVariables['TEST_DB_RUN_ID'] = $run
$process.EnvironmentVariables['TEST_AUTH_DB_PASSWORD'] = $reader
$process.EnvironmentVariables['TEST_AUTH_FIXTURE_DB_PASSWORD'] = $fixture
$process.EnvironmentVariables['TEST_AUTH_SYNTHETIC_PASSWORD'] = $synthetic
$child = [Diagnostics.Process]::Start($process)
try {
    $stdout = $child.StandardOutput.ReadToEndAsync()
    $stderr = $child.StandardError.ReadToEndAsync()
    $child.WaitForExit()
    $log = ($stdout.GetAwaiter().GetResult() + [Environment]::NewLine + $stderr.GetAwaiter().GetResult())
    $log = $log.Replace($reader, '[REDACTED]').Replace($fixture, '[REDACTED]').Replace($synthetic, '[REDACTED]')
    [IO.File]::WriteAllText((Join-Path $logDirectory 'maven-auth.log'), $log, [Text.UTF8Encoding]::new($false))
    if ($child.ExitCode -ne 0) { throw ('Authentication validation stopped. Review evidence in ' + $logDirectory) }
    Write-Host ('Authentication validation completed. Evidence: ' + $logDirectory)
} finally {
    $child.Dispose()
    foreach ($key in @('TEST_AUTH_DB_PASSWORD','TEST_AUTH_FIXTURE_DB_PASSWORD','TEST_AUTH_SYNTHETIC_PASSWORD')) {
        $process.EnvironmentVariables.Remove($key)
    }
    $reader = $fixture = $synthetic = $null
}
