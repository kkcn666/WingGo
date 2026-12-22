# WingGo backend: build (if needed) and run the executable jar on the local demo database.
# Local DEMO defaults only; production must inject real secrets via environment variables.
param(
  [int]$Port = 8081,
  [switch]$SkipBuild,
  [switch]$Offline
)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$server = Join-Path $root 'winggo-server'
$workspace = Split-Path -Parent $root
$jdk = if ($env:WINGGO_JDK_HOME) { $env:WINGGO_JDK_HOME } else { Join-Path $workspace 'tools\jdk17\jdk-17.0.21.1+2' }
$mvn = if ($env:WINGGO_MVN_CMD) { $env:WINGGO_MVN_CMD } else { Join-Path $workspace 'tools\maven\apache-maven-3.9.9\bin\mvn.cmd' }
$repo = Join-Path $server '.m2repo'
if (!$env:WINGGO_JDK_HOME -and !(Test-Path $jdk)) {
  $jdk = if ($env:JAVA_HOME) { $env:JAVA_HOME } else { Split-Path -Parent (Split-Path -Parent (Get-Command javac.exe).Source) }
}
if (!$env:WINGGO_MVN_CMD -and !(Test-Path $mvn) -and (Get-Command mvn.cmd -ErrorAction SilentlyContinue)) {
  $mvn = (Get-Command mvn.cmd).Source
}
if (!(Test-Path $jdk)) { throw "JDK 17 not found: $jdk (set WINGGO_JDK_HOME)" }
$env:JAVA_HOME = $jdk
$env:Path = "$jdk\bin;$env:Path"

# JWT secret: MUST come from the environment. For local demo runs only, fall back to a long demo value.
if (-not $env:WINGGO_JWT_SECRET) {
  $env:WINGGO_JWT_SECRET = 'winggo-local-demo-only-jwt-secret-please-replace-with-random-32bytes-2026'
  Write-Host '[WingGo] WARNING: WINGGO_JWT_SECRET not set; using LOCAL DEMO secret. Set your own env var in production.'
}
if (-not $env:WINGGO_JWT_EXPIRE_MINUTES) { $env:WINGGO_JWT_EXPIRE_MINUTES = '720' }
# Local demo database / Redis defaults (override with WINGGO_DB_* / WINGGO_REDIS_* env vars).
if (-not $env:WINGGO_DB_HOST) { $env:WINGGO_DB_HOST = '127.0.0.1' }
if (-not $env:WINGGO_DB_PORT) { $env:WINGGO_DB_PORT = '3307' }
if (-not $env:WINGGO_DB_NAME) { $env:WINGGO_DB_NAME = 'winggo' }
if (-not $env:WINGGO_DB_USER) { $env:WINGGO_DB_USER = 'winggo' }
if (-not $env:WINGGO_DB_PASSWORD) { $env:WINGGO_DB_PASSWORD = 'WingGoDb@2026' }
if (-not $env:WINGGO_REDIS_HOST) { $env:WINGGO_REDIS_HOST = '127.0.0.1' }
if (-not $env:WINGGO_REDIS_PORT) { $env:WINGGO_REDIS_PORT = '6379' }

$jar = Join-Path $server 'system-provider\target\winggo-server.jar'
if (!$SkipBuild -or !(Test-Path $jar)) {
  if ($SkipBuild) { throw "Jar not found: $jar (run mvn package first or omit -SkipBuild)" }
  if (!(Test-Path $mvn)) { throw "Maven not found: $mvn (set WINGGO_MVN_CMD)" }
  Write-Host '[WingGo] Building winggo-server.jar ...'
  Push-Location $server
  try {
    $buildArgs = @('-B', '-ntp', "-Dmaven.repo.local=$repo", '-DskipTests', 'package')
    if ($Offline) { $buildArgs += '-o' }
    & $mvn @buildArgs
    if ($LASTEXITCODE -ne 0) { throw "Maven package failed (exit $LASTEXITCODE)" }
  } finally { Pop-Location }
}
$tmpDir = Join-Path $server 'target\tmp'
New-Item -ItemType Directory -Force -Path $tmpDir | Out-Null
if (-not $env:WINGGO_TOMCAT_BASEDIR) { $env:WINGGO_TOMCAT_BASEDIR = Join-Path $server 'target\tomcat' }
Write-Host "[WingGo] Starting backend: http://127.0.0.1:$Port/api/v1 (health: /api/v1/health)"
& "$jdk\bin\java.exe" '-Dfile.encoding=UTF-8' '-Duser.timezone=Asia/Shanghai' "-Djava.io.tmpdir=$tmpDir" -jar $jar "--server.port=$Port"
