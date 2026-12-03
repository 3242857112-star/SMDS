param([string]$JdkHome = 'D:/java实验/.tools/jdk17/jdk-17.0.21+9', [string]$MavenHome = 'C:/Users/下点小雨/Documents/tools/apache-maven-3.9.6')
$ErrorActionPreference='Stop'
if (!(Test-Path "$JdkHome/bin/java.exe")) { throw '请通过 -JdkHome 指定已安装 JDK 17 路径' }
if (!(Test-Path "$MavenHome/bin/mvn.cmd")) { throw '请通过 -MavenHome 指定已安装 Maven 3.9.x 路径' }
$previousJavaHome=$env:JAVA_HOME
Push-Location $PSScriptRoot
try {
 $env:JAVA_HOME=$JdkHome
 & "$MavenHome/bin/mvn.cmd" '-Dmaven.repo.local=D:/java实验/.tools/m2-repository' spring-boot:run
 if ($LASTEXITCODE -ne 0) { throw '后端启动失败，请查看上方 Maven 输出' }
} finally { $env:JAVA_HOME=$previousJavaHome; Pop-Location }
