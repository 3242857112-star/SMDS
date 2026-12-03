param(
 [ValidateSet('Isolated','Round2','FinalSql','ReadOnly','Initialize')][string]$Mode='Isolated',
 [string]$JdkHome,[string]$MavenHome,[string]$DatabaseUser,[string]$SourceDatabase,
 [string]$MySqlClient='mysql',[switch]$AuthorizeProductionInitialization,[switch]$ValidateOnly
)
$ErrorActionPreference='Stop'
$project=Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
. (Join-Path $project 'backend/toolchain.ps1')
$tools=Resolve-SmdsToolchain -JdkHome $JdkHome -MavenHome $MavenHome
if($Mode -eq 'Initialize' -and !$AuthorizeProductionInitialization){throw 'Production initialization is disabled by default. Obtain independent user authorization and pass -AuthorizeProductionInitialization.'}
if($Mode -eq 'Round2' -and $SourceDatabase -notmatch '^smds_lab_v3_[A-Za-z0-9_]+$'){throw 'Round2 requires -SourceDatabase naming a first-round isolated database.'}
if($ValidateOnly){Write-Host 'Toolchain and safety arguments validated; no database connection made.';return}
if(!$DatabaseUser){$DatabaseUser=$env:SMDS_DB_USER}
if(!$DatabaseUser){throw 'Provide a locally provisioned -DatabaseUser; no account is supplied by default.'}
$classes=Join-Path $PSScriptRoot 'target/classes';$deps=Join-Path $PSScriptRoot 'target/dependency/*'
if(!(Test-Path -LiteralPath $classes)){throw 'Build this tool first: mvn -f tools/verification/pom.xml package (JDK 17).'}
if($Mode -eq 'Initialize'){
 if(!(Get-Command $MySqlClient -ErrorAction SilentlyContinue) -and !(Test-Path -LiteralPath $MySqlClient)){throw 'MySQL client not found. Use PATH or -MySqlClient <mysql executable>.'}
 $confirmation=Read-Host 'Type INITIALIZE_EMPTY_DORMITORY_MANAGEMENT only after independent user approval'
 if($confirmation -cne 'INITIALIZE_EMPTY_DORMITORY_MANAGEMENT'){throw 'Authorization confirmation not supplied; stopped before database connection.'}
}
$secret=Read-Host 'Local database password (hidden; never saved)' -AsSecureString
$ptr=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($secret);$info=$null;$process=$null
$stamp=Get-Date -Format 'yyyyMMdd-HHmmss-fff';$ev='tools/verification/evidence.local/'+$stamp
$cases='tools/verification/cases/'
$class='IsolationVerifier';$arguments=@($ev,($cases+'fixture.sql'),($cases+'check-cases.tsv'))
switch($Mode){
 'Round2' {$class='SupplementVerifier';$arguments=@($ev,($cases+'fixture.sql'),($cases+'boundary-cases.tsv'))}
 'FinalSql' {$class='FinalSqlVerifier';$arguments=@($ev,'sql/schema.sql','sql/data.sql',($cases+'expected-columns.tsv'))}
 'ReadOnly' {$class='DatabasePreflight';$arguments=@($ev,($ev+'/report.md'))}
 'Initialize' {$class='ProductionInitializer';$arguments=@($ev)}
}
Push-Location $project
try {
 $info=New-Object Diagnostics.ProcessStartInfo;$info.FileName=$tools.Java;$info.UseShellExecute=$false
 $info.WorkingDirectory=$project
 $quoted=@($arguments | ForEach-Object {'"'+$_+'"'})
 $info.Arguments='-cp "'+$classes+';'+$deps+'" '+$class+' '+($quoted -join ' ')
 $info.EnvironmentVariables['SMDS_DB_USER']=$DatabaseUser
 $info.EnvironmentVariables['DB_USERNAME']=$DatabaseUser
 $info.EnvironmentVariables['SMDS_SOURCE_DB']=$SourceDatabase
 if($Mode -eq 'ReadOnly'){$info.EnvironmentVariables['DB_PASSWORD']=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr)}else{$info.EnvironmentVariables['SMDS_TEST_PASSWORD']=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr)}
 $info.EnvironmentVariables.Remove('SMDS_ALLOW_PRODUCTION_INIT')
 if($Mode -eq 'Initialize'){$info.EnvironmentVariables['SMDS_ALLOW_PRODUCTION_INIT']='YES_INITIALIZE_EMPTY_FORMAL_DB';$info.EnvironmentVariables['SMDS_MYSQL_CLIENT']=$MySqlClient}
 $process=New-Object Diagnostics.Process;$process.StartInfo=$info;[void]$process.Start()
 $info.EnvironmentVariables.Remove('DB_PASSWORD');$info.EnvironmentVariables.Remove('SMDS_TEST_PASSWORD')
 $process.WaitForExit();if($process.ExitCode -ne 0){throw 'Verification stopped with an error. Preserve local evidence; do not retry or clean databases automatically.'}
 Write-Host ('Completed. Local evidence: '+$ev)
} finally {
 if($info){$info.EnvironmentVariables.Remove('DB_PASSWORD');$info.EnvironmentVariables.Remove('SMDS_TEST_PASSWORD');$info.EnvironmentVariables.Remove('SMDS_ALLOW_PRODUCTION_INIT')}
 if($process){$process.Dispose()};[Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr);$secret.Dispose();Pop-Location
}
