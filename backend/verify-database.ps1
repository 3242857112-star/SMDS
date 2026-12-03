param([string]$JdkHome,[string]$DatabaseName,[string]$DatabaseUser,[switch]$AllowFormalReadOnly)
# Database target must come from -DatabaseName or DB_NAME; no database fallback is allowed.
$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot 'toolchain.ps1')
$tools=Resolve-SmdsToolchain -JdkHome $JdkHome
if(!$DatabaseName){$DatabaseName=$env:DB_NAME}
if(!$DatabaseUser){$DatabaseUser=$env:DB_USERNAME}
if(!$DatabaseName -or !$DatabaseUser){throw 'Supply -DatabaseName and -DatabaseUser or DB_NAME / DB_USERNAME. No database is selected by default.'}
if($DatabaseName -eq 'dormitory_management' -and !$AllowFormalReadOnly){throw 'Formal database read requires explicit -AllowFormalReadOnly.'}
if($DatabaseName -notmatch '^[A-Za-z0-9_]+$'){throw 'Invalid database name.'}
$jar=Join-Path $PSScriptRoot 'target/dormitory-management-0.0.1-SNAPSHOT.jar'
if(!(Test-Path -LiteralPath $jar)){throw 'Backend jar missing. Build backend with mvn verify first.'}
$secret=Read-Host 'Local database password (hidden; never saved)' -AsSecureString
$ptr=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($secret)
$process=$null;$info=$null
try{
 $info=New-Object Diagnostics.ProcessStartInfo
 $info.FileName=$tools.Java
 $info.Arguments='-jar "'+$jar+'" --spring.profiles.active=db,db-check --spring.main.web-application-type=none --spring.main.banner-mode=off'
 $info.UseShellExecute=$false;$info.CreateNoWindow=$true;$info.RedirectStandardOutput=$true;$info.RedirectStandardError=$true
 $info.EnvironmentVariables['DB_NAME']=$DatabaseName;$info.EnvironmentVariables['DB_USERNAME']=$DatabaseUser
 $info.EnvironmentVariables['DB_PASSWORD']=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr)
 $process=New-Object Diagnostics.Process;$process.StartInfo=$info;[void]$process.Start();$info.EnvironmentVariables.Remove('DB_PASSWORD')
 $stdout=$process.StandardOutput.ReadToEndAsync();$stderr=$process.StandardError.ReadToEndAsync()
 if(!$process.WaitForExit(45000)){$process.Kill();$process.WaitForExit();throw 'Database check timed out; no initialization was requested.'}
 $text=$stdout.GetAwaiter().GetResult();[void]$stderr.GetAwaiter().GetResult()
 if($process.ExitCode -ne 0 -or !$text.Contains('DATABASE_CHECK_OK database='+$DatabaseName+' charset=utf8mb4')){throw 'Database check failed. Verify service, database and local credentials; raw logs are not saved.'}
 Write-Host 'Read-only JDBC check passed. No database data was changed.'
}finally{if($info){$info.EnvironmentVariables.Remove('DB_PASSWORD')};if($process){$process.Dispose()};[Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr);$secret.Dispose()}
