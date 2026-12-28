param([ValidateSet('start','stop')] [string]$Action='start', [switch]$NoBrowser, [switch]$Lan, [switch]$EnableAI)
$ErrorActionPreference='Stop'
$initialKey=$env:DEEPSEEK_API_KEY
$initialEnabled=$env:WINGGO_AI_ENABLED
$backendKey=$initialKey
$env:DEEPSEEK_API_KEY=$null
$root=Split-Path $PSScriptRoot
Set-Location -LiteralPath $root
$data=Join-Path $env:LOCALAPPDATA 'WingGoDemo3307'
$run=Join-Path $root 'runtime\launcher'
$ports=@{db=3307; api=8081; pc=5175; mobile=5174}
$pc='http://127.0.0.1:5175'
$mobile='http://127.0.0.1:5174'
$jar='winggo-server/system-provider/target/winggo-server.jar'
$lock=[Threading.Mutex]::new($false,'Local\WingGoDemo3307Launcher')
function Test-LocalPort([int]$Port){
    $tcp=[Net.Sockets.TcpClient]::new()
    try { $tcp.Connect('127.0.0.1',$Port); return $true }
    catch { return $false }
    finally { $tcp.Dispose() }
}
function Get-DemoSecret($Name){
    $value=Get-Content -LiteralPath "$data\$Name.dpapi" | ConvertTo-SecureString
    return [Net.NetworkCredential]::new('', $value).Password
}
function Get-ManagedProcess($Name){
    $file="$run\$Name.json"
    if(!(Test-Path -LiteralPath $file)){return}
    $record=Get-Content -LiteralPath $file -Raw | ConvertFrom-Json
    $proc=Get-Process -Id $record.id -ErrorAction SilentlyContinue
    if($proc -and $proc.StartTime.ToUniversalTime().Ticks.ToString() -eq $record.created -and $proc.ProcessName -eq $record.image){return $proc}
}
function Start-Component($Name,$Exe,$Arguments,$WorkDir){
    if((Get-ManagedProcess $Name) -or (Test-LocalPort $ports[$Name])){ return }
    $proc=Start-Process -FilePath $Exe -ArgumentList $Arguments -WorkingDirectory $WorkDir -WindowStyle Hidden -PassThru -RedirectStandardOutput "$run\$Name.log" -RedirectStandardError "$run\$Name.err.log"
    if($proc.HasExited){throw "$Name 启动失败，请检查 $run"}
    @{id=$proc.Id;created=$proc.StartTime.ToUniversalTime().Ticks.ToString();image=$proc.ProcessName} | ConvertTo-Json | Set-Content "$run\$Name.json" -Encoding UTF8
}
function Wait-Component($Name,$Probe,[int]$Seconds=50){
    $until=(Get-Date).AddSeconds($Seconds)
    do {
        if((& $Probe)){return}
        Start-Sleep -Milliseconds 700
    } while((Get-Date) -lt $until)
    throw "$Name 未就绪。请检查端口 $($ports[$Name]) 是否被占用，以及 $run 下的 $Name.log 和 $Name.err.log。"
}
function Test-DemoDatabase {
    $prev=$env:MYSQL_PWD
    try {
        $env:MYSQL_PWD=Get-DemoSecret app
        $row=& mysql.exe --no-defaults --host=127.0.0.1 --port=3307 --connect-timeout=3 -uwinggo -N -B --raw winggo -e 'SELECT @@datadir,@@read_only,@@super_read_only,EXISTS(SELECT 1 FROM sys_user)'
        if($LASTEXITCODE -ne 0 -or !$row){throw '无法用本机演示账号访问 3307 的 winggo 数据库。'}
        $parts=$row -split "`t"
        if($parts[0].TrimEnd('\','/') -ne $data){throw '3307 不是 WingGo 演示实例，请检查端口。'}
        if($parts[1] -ne '0' -or $parts[2] -ne '0'){throw '演示库为只读，不能下单。请先检查数据库设置。'}
        if($parts[3] -ne '1'){throw '演示库缺少用户数据。'}
    } finally {$env:MYSQL_PWD=$prev}
}
function Test-WingGoHealth($Base){
    try {
        $h=(Invoke-RestMethod "$Base/api/v1/health" -TimeoutSec 4).data
        return ($h.service -eq 'winggo-server' -and $h.status -eq 'UP' -and $h.database -eq 'UP' -and $h.redis -eq 'UP')
    } catch {return $false}
}
function Test-WingGoSite($Base,$Marker){
    try {
        $html=(Invoke-WebRequest "$Base/" -UseBasicParsing -TimeoutSec 5).Content
        return ($html -match 'WingGo' -and $html -match $Marker -and (Test-WingGoHealth $Base))
    } catch {return $false}
}
function Stop-Components {
    foreach($name in 'mobile','pc','api','db'){
        $proc=Get-ManagedProcess $name
        if(!$proc){continue}
        if($name -eq 'db'){
            $prev=$env:MYSQL_PWD
            try {
                $env:MYSQL_PWD=Get-DemoSecret admin
                $dir=& mysql.exe --no-defaults --host=127.0.0.1 --port=3307 -uroot -N -B --raw -e 'SELECT @@datadir'
                if(!$dir -or $dir.TrimEnd('\','/') -ne $data){throw '无法确认演示库目录，已保留数据库进程。'}
                & mysqladmin.exe --no-defaults --host=127.0.0.1 --port=3307 -uroot shutdown
                if($LASTEXITCODE){throw '演示数据库未能正常关闭。'}
            } finally {$env:MYSQL_PWD=$prev}
        } else {Stop-Process -InputObject $proc -ErrorAction Stop}
        if(!$proc.WaitForExit(15000)){throw "$name 关闭超时。"}
        Remove-Item -LiteralPath "$run\$name.json"
        Write-Host "已关闭 $name"
    }
    Write-Host '本启动器管理的 WingGo 进程已关闭。系统服务保持不变。'
}
$held=$false
try {
    try {$held=$lock.WaitOne(0)} catch [Threading.AbandonedMutexException] {$held=$true}
    if(!$held){throw '已有启动或关闭操作在执行，请稍候。'}
    if($Action -eq 'stop'){Stop-Components;return}
    [void](New-Item -ItemType Directory -Force -Path $run)
    foreach($exe in 'mysqld.exe','mysql.exe','mysqladmin.exe','java.exe','node.exe'){
        if(!(Get-Command $exe -ErrorAction SilentlyContinue)){throw "找不到 $exe，请确认已安装并加入 PATH。"}
    }
    foreach($file in $jar,"$data\winggo","$data\app.dpapi","$data\admin.dpapi",'winggo-pc-web/node_modules/vite/bin/vite.js','winggo-mobile-web/node_modules/vite/bin/vite.js'){
        if(!(Test-Path -LiteralPath $file)){throw "缺少 $file，请恢复本机演示环境后再启动。"}
    }
    Write-Host '[1/4] 检查 Redis 和演示数据库...'
    if(!(Test-LocalPort 6379)){
        try {Start-Service Redis} catch {throw '请在 Windows 服务中启动 Redis，再双击启动文件。'}
    }
    Start-Component db 'mysqld.exe' @('--no-defaults','--console',("--datadir=`"$data`""),'--bind-address=127.0.0.1','--port=3307','--mysqlx=OFF') $root
    Wait-Component db {Test-LocalPort 3307}
    Test-DemoDatabase
    Write-Host '[2/4] 等待后端、数据库及缓存就绪...'
    if($EnableAI -and (Test-LocalPort 8081)){throw '请先关闭已运行的 WingGo 后端，再开启 AI。'}
    if(!(Test-LocalPort 8081)){
        if($EnableAI){
            $env:WINGGO_AI_ENABLED='true'
            if(!$backendKey){$backendKey=[Environment]::GetEnvironmentVariable('DEEPSEEK_API_KEY','User')}
            if(!$backendKey){
                $secret=Read-Host '请输入新建的 DeepSeek 密钥（输入隐藏，仅本次启动使用）' -AsSecureString
                $backendKey=[Net.NetworkCredential]::new('',$secret).Password
                $secret.Dispose()
            }
            if(!$backendKey){throw '未提供密钥。'}
        }
        $env:DEEPSEEK_API_KEY=$backendKey
        $env:WINGGO_DB_HOST='127.0.0.1';$env:WINGGO_DB_PORT='3307';$env:WINGGO_DB_NAME='winggo'
        $env:WINGGO_REDIS_HOST='127.0.0.1';$env:WINGGO_REDIS_PORT='6379'
        $env:WINGGO_DB_USER='winggo';$env:WINGGO_DB_PASSWORD=Get-DemoSecret app
        $env:WINGGO_JWT_SECRET=[guid]::NewGuid().ToString('N')+[guid]::NewGuid().ToString('N')
        try {Start-Component api 'java.exe' @('-jar',$jar,'--server.address=127.0.0.1','--server.port=8081') $root}
        finally {$env:DEEPSEEK_API_KEY=$null;$backendKey=$null;$env:WINGGO_DB_PASSWORD=$null;$env:WINGGO_JWT_SECRET=$null}
    }
    Wait-Component api {Test-WingGoHealth 'http://127.0.0.1:8081'} 90
    $listen='127.0.0.1'
    if($Lan){
        $listen=Get-NetIPConfiguration | Where-Object { $_.IPv4DefaultGateway -and $_.NetAdapter.Status -eq 'Up' } |
            ForEach-Object { $_.IPv4Address.IPAddress } | Where-Object { $_ -match '^(192\.168|10|172\.(1[6-9]|2[0-9]|3[01]))\.' } | Select-Object -First 1
        if(!$listen){throw '未找到局域网地址，请连接可信 WiFi。'}
        $pc="http://${listen}:5175"
        $mobile="http://${listen}:5174"
    }
    foreach($name in 'pc','mobile'){
        if((Get-ManagedProcess $name) -and !(Get-NetTCPConnection -State Listen -LocalPort $ports[$name] -LocalAddress $listen -ErrorAction SilentlyContinue)){
            throw '切换网络模式前请先运行关闭WingGo.cmd。'
        }
    }
    Write-Host '[3/4] 启动工作台和点餐平台...'
    $env:VITE_WORKSPACE_PORT='5175'
    $env:VITE_API_TARGET='http://127.0.0.1:8081'
    foreach($name in 'pc','mobile'){
        Start-Component $name 'node.exe' @('node_modules/vite/bin/vite.js','--host',$listen,'--port',$ports[$name],'--strictPort') "$root\winggo-$name-web"
    }
    Write-Host '[4/4] 检查页面与接口连接...'
    Wait-Component pc {Test-WingGoSite $pc '0a213b'}
    Wait-Component mobile {Test-WingGoSite $mobile '0b6b64'}
    Write-Host "WingGo 已启动。工作台 $pc   点餐平台 $mobile" -ForegroundColor Green
    if(!$NoBrowser){ Start-Process $pc;Start-Process $mobile }
} catch {
    Write-Host "操作失败：$($_.Exception.Message)" -ForegroundColor Red
    exit 1
} finally {
    $env:DEEPSEEK_API_KEY=$initialKey
    $env:WINGGO_AI_ENABLED=$initialEnabled
    if($held){$lock.ReleaseMutex()}
    $lock.Dispose()
}
