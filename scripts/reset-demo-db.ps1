# 翼递 WingGo · 重置本机演示数据库（MySQL 8）
# 默认值仅为本机演示环境；其他环境用环境变量覆盖。
# 用法： powershell -ExecutionPolicy Bypass -File scripts/reset-demo-db.ps1
param(
  [string]$Mysql = $(if ($env:WINGGO_MYSQL) { $env:WINGGO_MYSQL } else { 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe' }),
  [string]$DbHost = $(if ($env:WINGGO_DB_HOST) { $env:WINGGO_DB_HOST } else { '127.0.0.1' }),
  [string]$Port = $(if ($env:WINGGO_DB_PORT) { $env:WINGGO_DB_PORT } else { '3307' }),
  [string]$User = $(if ($env:WINGGO_DB_USER) { $env:WINGGO_DB_USER } else { 'winggo' }),
  [string]$Password = $(if ($env:WINGGO_DB_PASSWORD) { $env:WINGGO_DB_PASSWORD } else { 'WingGoDb@2026' })
)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$schema = (Join-Path $root 'database\schema.sql').Replace('\', '/')
$seed = (Join-Path $root 'database\seed.sql').Replace('\', '/')
if (!(Test-Path $Mysql)) { throw "未找到 mysql.exe：$Mysql（请设置 WINGGO_MYSQL）" }
Write-Host "[WingGo] 重建 schema：$schema"
& $Mysql "--host=$DbHost" "--port=$Port" "--user=$User" "--password=$Password" --default-character-set=utf8mb4 -e "source $schema"
if ($LASTEXITCODE -ne 0) { throw "schema.sql 执行失败（exit $LASTEXITCODE）" }
Write-Host "[WingGo] 载入 seed：$seed"
& $Mysql "--host=$DbHost" "--port=$Port" "--user=$User" "--password=$Password" --default-character-set=utf8mb4 -e "source $seed"
if ($LASTEXITCODE -ne 0) { throw "seed.sql 执行失败（exit $LASTEXITCODE）" }
Write-Host "[WingGo] 演示库 winggo 已重置完成（口令同 README 演示账号）。"
