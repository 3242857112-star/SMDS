param([string]$JdkHome,[string]$MavenHome,[switch]$ValidateOnly)
$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot 'toolchain.ps1')
$tools=Resolve-SmdsToolchain -JdkHome $JdkHome -MavenHome $MavenHome -RequireMaven
if($ValidateOnly){Write-Host 'JDK 17 and Maven validated; application not started.';return}
$oldJavaHome=$env:JAVA_HOME
Push-Location $PSScriptRoot
try {
 $env:JAVA_HOME=$tools.JdkHome
 & $tools.Maven '-Dspring-boot.run.profiles=dev' spring-boot:run
 if($LASTEXITCODE -ne 0){throw 'Backend startup failed. Check Maven output and local port 8080.'}
} finally {$env:JAVA_HOME=$oldJavaHome;Pop-Location}
