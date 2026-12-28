param([ValidateSet('check','db','api','pc','mobile','enable-write')][string]$Action='check')
$ErrorActionPreference = 'Stop'
$data = Join-Path $env:LOCALAPPDATA 'WingGoDemo3307'
function Read-DemoPassword($name) {
  [System.Net.NetworkCredential]::new('', (Get-Content "$data\$name.dpapi" | ConvertTo-SecureString)).Password
}
Push-Location (Split-Path $PSScriptRoot)
try {
  switch ($Action) {
    'db' {
      if (!(Test-Path "$data\winggo")) { throw 'Demo database not found' }
      mysqld --no-defaults --console "--datadir=$data" --bind-address=127.0.0.1 --port=3307 --mysqlx=OFF
    }
    'api' {
      $env:WINGGO_DB_PORT='3307'
      $env:WINGGO_DB_USER='winggo'
      $env:WINGGO_DB_PASSWORD=Read-DemoPassword app
      $env:WINGGO_JWT_SECRET=[guid]::NewGuid().ToString('N')+[guid]::NewGuid().ToString('N')
      java -jar winggo-server/system-provider/target/winggo-server.jar --server.address=127.0.0.1 --server.port=8081
    }
    {$_ -in 'pc','mobile'} {
      $env:VITE_WORKSPACE_PORT='5175'
      $env:VITE_API_TARGET='http://127.0.0.1:8081'
      $port=if ($Action -eq 'pc') {5175} else {5174}
      Set-Location "winggo-$Action-web"
      npm.cmd run dev -- --host 127.0.0.1 --port $port --strictPort
    }
    default {
      $old=$env:MYSQL_PWD
      try {
        $env:MYSQL_PWD=Read-DemoPassword admin
        $options=@('--no-defaults','--host=127.0.0.1','-P3307','-uroot','-N','-B','--raw')
        $dir=mysql @options -e 'SELECT @@datadir'
        if ($LASTEXITCODE -or !$dir -or $dir.TrimEnd('\','/') -ne $data) { throw 'Unexpected MySQL instance' }
        if ($Action -eq 'enable-write') {
          mysql @options -e 'SET GLOBAL read_only=OFF'
          if ($LASTEXITCODE) { throw 'Cannot enable demo writes' }
        }
        mysql @options -e "SHOW GLOBAL VARIABLES WHERE Variable_name IN ('read_only','super_read_only')"
      } finally { $env:MYSQL_PWD=$old }
      (Invoke-RestMethod http://127.0.0.1:8081/api/v1/health).data
    }
  }
} finally { Pop-Location }
