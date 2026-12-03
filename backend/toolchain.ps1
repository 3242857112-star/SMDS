function Resolve-SmdsToolchain {
 param([string]$JdkHome,[string]$MavenHome,[switch]$RequireMaven)
 $javaPath=$null
 if($JdkHome){$javaPath=Join-Path $JdkHome 'bin/java.exe'}else{
  $command=Get-Command java -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
  if($command){$javaPath=$command.Source}
 }
 if(!$javaPath -or !(Test-Path -LiteralPath $javaPath)){throw 'Java not found. Put JDK 17 on PATH or pass -JdkHome <installed JDK 17 directory>.'}
 $nativePreference=$ErrorActionPreference
 try{$ErrorActionPreference='Continue';$javaInfo=(& $javaPath '-XshowSettings:properties' '-version' 2>&1 | Out-String);$javaExit=$LASTEXITCODE}finally{$ErrorActionPreference=$nativePreference}
 if($javaExit -ne 0){throw 'Java version inspection failed.'}
 if($javaInfo -notmatch 'java\.version\s*=\s*17(?:[.\s]|$)'){throw 'JDK 17 is required. Select a JDK 17 installation with -JdkHome; no system variables were changed.'}
 $match=[regex]::Match($javaInfo,'(?m)^\s*java\.home\s*=\s*(.+)$')
 if(!$match.Success){throw 'Cannot determine the selected Java home.'}
 if($JdkHome){$resolvedHome=(Resolve-Path -LiteralPath $JdkHome).Path}else{
  $candidate=Split-Path (Split-Path $javaPath -Parent) -Parent
  if(Test-Path -LiteralPath (Join-Path $candidate 'bin/javac.exe')){$resolvedHome=$candidate}else{$resolvedHome=$match.Groups[1].Value.Trim()}
 }
 if(!(Test-Path -LiteralPath (Join-Path $resolvedHome 'bin/javac.exe'))){throw 'A complete JDK 17 with javac is required.'}
 $mavenPath=$null
 if($RequireMaven){
  if($MavenHome){$mavenPath=Join-Path $MavenHome 'bin/mvn.cmd'}else{
   $m=Get-Command mvn.cmd -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
   if($m){$mavenPath=$m.Source}
  }
  if(!$mavenPath -or !(Test-Path -LiteralPath $mavenPath)){throw 'Maven not found. Put Maven 3.9.x on PATH or pass -MavenHome <installed Maven directory>.'}
  $previous=$env:JAVA_HOME
  try{$env:JAVA_HOME=$resolvedHome;$version=(& $mavenPath -v 2>&1 | Out-String);$exit=$LASTEXITCODE}finally{$env:JAVA_HOME=$previous}
  if($exit -ne 0 -or $version -notmatch 'Apache Maven 3\.9\.'){throw 'Maven 3.9.x is required. Check -MavenHome or PATH.'}
 }
 return @{Java=$javaPath;JdkHome=$resolvedHome;Maven=$mavenPath}
}
