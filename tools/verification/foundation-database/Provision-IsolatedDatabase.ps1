[CmdletBinding()]
param(
    [Parameter(Mandatory=$true)][string]$ApprovalId,
    [Parameter(Mandatory=$true)][string]$JdkHome,
    [Parameter(Mandatory=$true)][string]$MavenRepository
)
$ErrorActionPreference = 'Stop'
if ($ApprovalId -cne 'SMDS-FOUNDATION-DB-20261205') { throw 'Explicit reviewed approval is required.' }
$root = (Resolve-Path (Join-Path $PSScriptRoot '../../..')).ProviderPath
$java = Join-Path (Resolve-Path -LiteralPath $JdkHome).ProviderPath 'bin/java.exe'
$driver = Join-Path (Resolve-Path -LiteralPath $MavenRepository).ProviderPath 'com/mysql/mysql-connector-j/9.4.0/mysql-connector-j-9.4.0.jar'
$classes = Join-Path $root 'backend/target/test-classes'
if (!(Test-Path -LiteralPath $java) -or !(Test-Path -LiteralPath $driver) -or !(Test-Path (Join-Path $classes 'com/dormitory/foundation/support/IsolatedProvisioner.class'))) { throw 'Compile the reviewed test tools with JDK17 first; do not download automatically.' }
function Read-Private([string]$Prompt) {
    $secure = Read-Host $Prompt -AsSecureString
    $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try { return [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr) }
}
$admin = Read-Host 'Provisioning administrator username (local input only; never used for daily B/C tests)'
if ($admin -notmatch '^[A-Za-z0-9_]{1,32}$' -or $admin -like 'smds_it_*') { throw 'Use an explicitly supplied provisioning administrator, never a B/C/Setup account.' }
$secrets = @()
try {
    $secrets += Read-Private 'Administrator secret entered locally only; do not read project configuration or saved formal credentials'
    $secrets += Read-Private 'B account: separately generated random 6-128 character password (letters, digits, underscore, hyphen)'
    $secrets += Read-Private 'C account: independently generated random password'
    $secrets += Read-Private 'Setup account: independently generated random password'
    $id = [Guid]::NewGuid().ToString()
    $directory = Join-Path $root ('backend/target/foundation-database-validation/provision-' + $id)
    [IO.Directory]::CreateDirectory($directory) | Out-Null
    $psi = New-Object Diagnostics.ProcessStartInfo
    $psi.FileName = $java
    $psi.Arguments = '-cp "' + $classes + ';' + $driver + '" com.dormitory.foundation.support.IsolatedProvisioner ' + $ApprovalId + ' "' + $PSScriptRoot + '"'
    $psi.UseShellExecute = $false
    $psi.CreateNoWindow = $true
    $psi.RedirectStandardInput = $true
    $psi.RedirectStandardOutput = $true
    $psi.RedirectStandardError = $true
    $process = New-Object Diagnostics.Process
    $process.StartInfo = $psi
    [void]$process.Start()
    $stdout = $process.StandardOutput.ReadToEndAsync()
    $stderr = $process.StandardError.ReadToEndAsync()
    $writer = New-Object IO.StreamWriter($process.StandardInput.BaseStream, (New-Object Text.UTF8Encoding($false)))
    try { $writer.WriteLine($admin); foreach ($secret in $secrets) { $writer.WriteLine($secret) } }
    finally { $writer.Dispose() }
    $process.WaitForExit()
    $text = $stdout.Result + [Environment]::NewLine + $stderr.Result
    foreach ($secret in $secrets) { if ($secret) { $text = $text.Replace($secret, '[REDACTED]') } }
    [IO.File]::WriteAllText((Join-Path $directory 'provision.log'), $text, (New-Object Text.UTF8Encoding($false)))
    if ($process.ExitCode -ne 0) { throw ('Provisioning stopped. Preserve partial test objects; inspect local evidence: ' + $directory) }
    Write-Output ('Approved isolated provisioning completed. Evidence: ' + $directory)
} finally { $secrets = $null }
