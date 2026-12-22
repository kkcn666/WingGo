# WingGo backend: run Maven tests against winggo_test with JDK 17 (Windows PowerShell 5.1+ / PowerShell 7+).
# The Maven local repository is kept inside winggo-server\.m2repo so the build never depends on
# the user profile ACLs. Override paths via WINGGO_JDK_HOME / WINGGO_MVN_CMD if needed.
param(
  [switch]$Clean,
  [string]$TestPattern = ''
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
if (!(Test-Path $mvn)) { throw "Maven not found: $mvn (set WINGGO_MVN_CMD)" }
$env:JAVA_HOME = $jdk
$env:Path = "$jdk\bin;$env:Path"
# Some restricted Windows environments deny writing the user's %TEMP%; keep JVM temp files under target\.
$tmpDir = Join-Path $server 'target\tmp'
New-Item -ItemType Directory -Force -Path $tmpDir | Out-Null
$env:TEMP = $tmpDir
$env:TMP = $tmpDir
Write-Host "[WingGo] JAVA_HOME=$jdk"
Write-Host "[WingGo] Maven=$mvn"
Write-Host "[WingGo] TEMP=$tmpDir"

# Test defaults (winggo_test on the local MySQL 3307; override via WINGGO_TEST_DB_* env vars).
if (-not $env:WINGGO_TEST_DB_HOST) { $env:WINGGO_TEST_DB_HOST = '127.0.0.1' }
if (-not $env:WINGGO_TEST_DB_PORT) { $env:WINGGO_TEST_DB_PORT = '3307' }
if (-not $env:WINGGO_TEST_DB_NAME) { $env:WINGGO_TEST_DB_NAME = 'winggo_test' }
if (-not $env:WINGGO_TEST_DB_USER) { $env:WINGGO_TEST_DB_USER = 'winggo' }
if (-not $env:WINGGO_TEST_DB_PASSWORD) { $env:WINGGO_TEST_DB_PASSWORD = 'WingGoDb@2026' }
if (-not $env:WINGGO_TEST_REDIS_HOST) { $env:WINGGO_TEST_REDIS_HOST = '127.0.0.1' }
if (-not $env:WINGGO_TEST_REDIS_PORT) { $env:WINGGO_TEST_REDIS_PORT = '6379' }
# Tests use a dedicated Redis logical DB (15) so a live demo instance on DB 0 cannot pollute test caches.
if (-not $env:WINGGO_TEST_REDIS_DATABASE) { $env:WINGGO_TEST_REDIS_DATABASE = '15' }

if ($Clean) {
  # 先执行 clean（会删除 target/），再重建 target\tmp，避免 TEMP 指向刚被删除的目录。
  Push-Location $server
  try {
    & $mvn -B -ntp "-Dmaven.repo.local=$repo" clean
    if ($LASTEXITCODE -ne 0) { throw "Maven clean failed (exit $LASTEXITCODE)" }
  } finally { Pop-Location }
  New-Item -ItemType Directory -Force -Path $tmpDir | Out-Null
}
$mvnArgs = @('-B', '-ntp', "-Dmaven.repo.local=$repo", 'test')
if ($TestPattern) { $mvnArgs += @("-Dtest=$TestPattern", "-Dsurefire.failIfNoSpecifiedTests=false") }
Push-Location $server
try {
  & $mvn @mvnArgs
  $code = $LASTEXITCODE
} finally {
  Pop-Location
}
if ($code -ne 0) { throw "Maven test failed with exit code $code" }
Write-Host '[WingGo] mvn test finished: see winggo-server\system-provider\target\surefire-reports for details.'
