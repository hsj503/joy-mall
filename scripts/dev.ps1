#Requires -Version 7.4
<#
.SYNOPSIS
    检查、启动或停止 JoyMall 本地开发服务（Windows 上的 PowerShell 7.4+）。
.EXAMPLE
    pwsh -File ./scripts/dev.ps1 -Action start -Build -Install -DelayMs 10000
#>
[CmdletBinding()]
param(
    [ValidateSet('check', 'start', 'status', 'stop')]
    [string] $Action = 'check',
    [switch] $Build,
    [switch] $Install,
    [switch] $BackendOnly,
    [ValidateRange(1, 2147483647)]
    [int] $DelayMs = 900000,
    [string] $MavenPath,
    [ValidateRange(10, 900)]
    [int] $TimeoutSec = 180
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
if (-not $IsWindows) { throw '该脚本仅支持 Windows 上的 PowerShell 7.4+。' }
if ($Install -and $BackendOnly) { throw '仅后端模式无需 -Install。' }

$root = Split-Path $PSScriptRoot -Parent
$backend = Join-Path $root 'mall-master'
$logs = Join-Path $root 'logs/dev'
$services = @(
    @{ Name = 'mall-search'; Port = 8081 }
    @{ Name = 'mall-ai'; Port = 8083 }
    @{ Name = 'mall-admin'; Port = 8080 }
    @{ Name = 'mall-portal'; Port = 8085 }
    if (-not $BackendOnly) {
        @{ Name = 'mall-app-web'; Port = 5173; Entry = 'node_modules/@dcloudio/vite-plugin-uni/bin/uni.js' }
        @{ Name = 'mall-admin-web'; Port = 5174; Entry = 'node_modules/vite/bin/vite.js' }
    }
)
foreach ($s in $services) {
    $s.Web = $s.ContainsKey('Entry')
    $s.State = Join-Path $logs "$($s.Name).json"
    $s.Dir = if ($s.Web) { Join-Path $root $s.Name } else { $backend }
    if (-not $s.Web) { $s.Entry = "$($s.Name)/target/$($s.Name)-1.0-SNAPSHOT.jar" }
}

function Test-LocalPort([int] $Port) {
    $client = [Net.Sockets.TcpClient]::new()
    try {
        return $client.ConnectAsync('127.0.0.1', $Port).Wait(500) -and $client.Connected
    } catch { return $false }
    finally { $client.Dispose() }
}

# 端口只用来检查就绪状态。停止服务时同时核对启动时间、可执行文件和每次随机生成的标记。
function Get-ManagedProcess($Service) {
    if (-not (Test-Path -LiteralPath $Service.State -PathType Leaf)) { return }
    $record = Get-Content -LiteralPath $Service.State -Raw | ConvertFrom-Json
    $process = Get-Process -Id $record.Id -ErrorAction SilentlyContinue
    if (-not $process -or $process.StartTime.ToFileTimeUtc().ToString() -ne $record.Started) { return }
    $expected = if ($Service.Web) { 'node' } else { 'java' }
    $info = Get-CimInstance Win32_Process -Filter "ProcessId=$($process.Id)"
    if (-not $info) { return }
    $cmd = [string]$info.CommandLine
    if ($process.ProcessName -ne $expected -or $record.Marker -notmatch '^joymall-[a-f0-9]{32}$' -or
        -not $cmd.Contains($record.Marker) -or -not $cmd.Contains($Service.Entry)) {
        throw "$($Service.Name) 的进程身份不匹配，保留原进程。请检查 $($Service.State)"
    }
    return $process
}

function Show-LocalStatus {
    foreach ($s in $services) {
        $process = Get-ManagedProcess $s
        $live = Test-LocalPort $s.Port
        $state = if ($process -and $live) { "就绪 PID=$($process.Id)" }
                 elseif ($process) { "等待监听 PID=$($process.Id)" }
                 elseif ($live) { '外部进程占用' } else { '未运行' }
        Write-Host ('{0,-16} http://127.0.0.1:{1}  {2}' -f $s.Name, $s.Port, $state)
    }
}

if ($Action -eq 'status') { Show-LocalStatus; return }
if ($Action -eq 'stop') {
    [Array]::Reverse($services)
    foreach ($s in $services) {
        $process = Get-ManagedProcess $s
        if ($process) {
            Stop-Process -InputObject $process -ErrorAction Stop
            if (-not $process.WaitForExit(10000)) { throw "$($s.Name) 停止超时。" }
            Write-Host "已停止 $($s.Name)"
        }
        if (Test-Path -LiteralPath $s.State -PathType Leaf) { Remove-Item -LiteralPath $s.State }
    }
    return
}

function Resolve-MavenCommand {
    if ($MavenPath) {
        if (Test-Path -LiteralPath "$MavenPath.cmd" -PathType Leaf) {
            return (Get-Item -LiteralPath "$MavenPath.cmd").FullName
        }
        $cmd = Get-Command $MavenPath -CommandType Application -ErrorAction SilentlyContinue
        if ($cmd) { return $cmd.Source }
        return
    }
    if ($env:MAVEN_HOME) {
        $path = Join-Path $env:MAVEN_HOME 'bin/mvn.cmd'
        if (Test-Path -LiteralPath $path -PathType Leaf) { return $path }
    }
    $cmd = Get-Command mvn.cmd -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
}

function Get-LocalPort([string] $Url, [int] $DefaultPort) {
    if (-not $Url) { return $DefaultPort }
    if ($Url -notmatch '://') { $Url = 'http://' + $Url }
    $uri = [uri]($Url -replace '^jdbc:', '')
    if (-not $uri.IsLoopback) { throw '开发启动器只接受本机中间件，请检查 SPRING_* 地址。' }
    if ($uri.Port -gt 0) { return $uri.Port }
    return $DefaultPort
}

$issues = [Collections.Generic.List[string]]::new()
$required = @('MALL_DB_PASSWORD','MALL_ADMIN_JWT_SECRET','MALL_PORTAL_JWT_SECRET','MALL_AI_JWT_SECRET')
foreach ($key in $required) {
    if ([string]::IsNullOrWhiteSpace([Environment]::GetEnvironmentVariable($key))) { $issues.Add("缺少 $key") }
}
if (-not $env:MALL_AI_COPY_KEY) { Write-Warning 'MALL_AI_COPY_KEY 未设置，后台 AI 文案服务间鉴权不可用。' }
if (-not $env:JAVA_HOME -or
    -not (Test-Path -LiteralPath "$env:JAVA_HOME/bin/javac.exe") -or
    -not (Test-Path -LiteralPath "$env:JAVA_HOME/release") -or
    -not (Select-String -LiteralPath "$env:JAVA_HOME/release" -Pattern '^JAVA_VERSION="17[."]' -Quiet)) {
    $issues.Add('请将 JAVA_HOME 指向完整 JDK 17。')
}
if ($Build) {
    $mvn = Resolve-MavenCommand
    if (-not $mvn) { $issues.Add('未找到 Maven，请设置 MAVEN_HOME 或传入 -MavenPath 指向 mvn.cmd。') }
}
if (-not $BackendOnly) {
    $node = Get-Command node.exe -ErrorAction SilentlyContinue
    if (-not $node) { $issues.Add('找不到 node.exe。') }
    else {
        $v = [version]((& $node.Source --version).TrimStart('v'))
        if ($v -lt [version]'22.12.0' -and ($v.Major -ne 20 -or $v.Minor -lt 19)) {
            $issues.Add('后台前端要求 Node 20.19+（20.x）或 22.12+。')
        }
    }
    if ($Install) {
        $npm = Get-Command npm.cmd -ErrorAction SilentlyContinue
        if (-not $npm) { $issues.Add('找不到 npm.cmd。') }
    }
}
$deps = @{
    MySQL = Get-LocalPort $env:SPRING_DATASOURCE_URL 3306
    Elasticsearch = Get-LocalPort $env:SPRING_ELASTICSEARCH_URIS 9200
    Redis = $env:SPRING_DATA_REDIS_PORT ?? 6379
    RabbitMQ = $env:SPRING_RABBITMQ_PORT ?? 5672
    MongoDB = Get-LocalPort $env:SPRING_DATA_MONGODB_URI ($env:SPRING_DATA_MONGODB_PORT ?? 27017)
}
foreach ($dep in $deps.GetEnumerator()) {
    if (-not (Test-LocalPort $dep.Value)) { $issues.Add("$($dep.Key) 本机端口 $($dep.Value) 未就绪。") }
}
$pending = @(
    foreach ($s in $services) {
        if (Get-ManagedProcess $s) {
            if (($Build -and -not $s.Web) -or ($Install -and $s.Web)) {
                $issues.Add("$($s.Name) 仍在运行，请先 stop 再更新构建或依赖。")
            }
            continue
        }
        if (Test-LocalPort $s.Port) { $issues.Add("$($s.Name) 端口 $($s.Port) 已被其他进程占用。") }
        if (-not (Test-Path -LiteralPath (Join-Path $s.Dir $s.Entry) -PathType Leaf)) {
            if ($s.Web -and -not $Install) { $issues.Add("$($s.Name) 缺少前端依赖，可用 -Install。") }
            if (-not $s.Web -and -not $Build) { $issues.Add("$($s.Name) 缺少 JAR，可用 -Build。") }
        }
        $s
    }
)
if ($issues.Count) { throw ("预检未通过`n- " + ($issues -join "`n- ")) }
Write-Host "预检通过。应用只监听 127.0.0.1，portal 延迟关单队列 TTL 参数为 $DelayMs ms。"
if ($Action -eq 'check') { return }

$null = New-Item -ItemType Directory -Path $logs -Force
if ($Build) {
    Push-Location -LiteralPath $backend
    try {
        $modelKey = $env:MALL_AI_MODEL_KEY
        try {
            $env:MALL_AI_MODEL_KEY = $null
            & $mvn package '-DskipTests' '-Ddocker.skip=true'
            if ($LASTEXITCODE -ne 0) { throw "Maven 构建失败，退出码 $LASTEXITCODE。" }
        } finally {
            $env:MALL_AI_MODEL_KEY = $modelKey
            $modelKey = $null
        }
    } finally { Pop-Location }
}
$webEnv = @{
    VITE_API_BASE_URL = 'http://127.0.0.1:8085'
    VITE_AI_API_BASE_URL = '/_mall-ai'
    VITE_BASE_SERVER_URL = 'http://127.0.0.1:8080'
}
foreach ($key in (Get-ChildItem Env:).Name) {
    if ($key -match '^(MALL_|SPRING_|AI_)') { $webEnv[$key] = $null }
}
if ($Install) {
    foreach ($s in $services) {
        if (-not $s.Web) { continue }
        $installLog = Join-Path $logs "$($s.Name).install"
        $installer = Start-Process -FilePath $npm.Source -ArgumentList 'ci' -WorkingDirectory $s.Dir `
            -WindowStyle Hidden -Wait -PassThru -Environment $webEnv `
            -RedirectStandardOutput "$installLog.log" -RedirectStandardError "$installLog.err.log"
        if ($installer.ExitCode -ne 0) { throw "$($s.Name) npm ci 失败，见 $installLog.err.log" }
    }
}

function Start-LocalService($Service) {
    $marker = 'joymall-' + [guid]::NewGuid().ToString('N')
    $prefix = Join-Path $logs $Service.Name
    $settings = @{
        WorkingDirectory = $Service.Dir
        WindowStyle = 'Hidden'
        RedirectStandardOutput = "$prefix.log"
        RedirectStandardError = "$prefix.err.log"
        PassThru = $true
    }
    if ($Service.Web) {
        $settings.FilePath = $node.Source
        $settings.Environment = $webEnv
        $settings.ArgumentList = @("--title=$marker",$Service.Entry,'--host','127.0.0.1','--port',$Service.Port,'--strictPort')
    } else {
        $settings.FilePath = Join-Path $env:JAVA_HOME 'bin/java.exe'
        $settings.ArgumentList = @('-Xms256m','-Xmx512m',"-Djoymall.dev=$marker",'-jar',$Service.Entry,
            '--spring.profiles.active=dev','--server.address=127.0.0.1',"--server.port=$($Service.Port)",
            '--logging.level.com.macro.mall=info','--logging.level.com.macro.mall.common.log=off')
        if ($Service.Name -eq 'mall-portal') { $settings.ArgumentList += "--mall.order.close.delay-ms=$DelayMs" }
        if ($Service.Name -ne 'mall-ai') {
            $settings.Environment = @{ MALL_AI_MODEL_KEY = $null; AI_MODEL_APIKEY = $null }
        } elseif ($env:MALL_AI_USE_SYSTEM_PROXY -eq 'true') {
            $proxy = [System.Net.Http.HttpClient]::DefaultProxy.GetProxy([uri]'https://api.deepseek.com')
            if ($proxy -and $proxy.IsLoopback -and $proxy.Scheme -eq 'http') {
                $settings.ArgumentList = @("-Dhttps.proxyHost=$($proxy.Host)", "-Dhttps.proxyPort=$($proxy.Port)") + $settings.ArgumentList
            }
        }
    }
    $p = Start-Process @settings
    try {
        @{ Id=$p.Id; Started=$p.StartTime.ToFileTimeUtc().ToString(); Marker=$marker } |
            ConvertTo-Json | Set-Content -LiteralPath $Service.State -Encoding utf8NoBOM
        Write-Host "已启动 $($Service.Name) PID=$($p.Id)"
        return $p
    } catch {
        if (-not $p.HasExited) { Stop-Process -InputObject $p }
        throw
    }
}

$started = @{}
try {
    foreach ($s in $pending) { $started[$s.Name] = Start-LocalService $s }
    $deadline = [datetime]::UtcNow.AddSeconds($TimeoutSec)
    foreach ($s in $pending) {
        do {
            if ($started[$s.Name].HasExited) { throw "$($s.Name) 提前退出。" }
            if ([datetime]::UtcNow -gt $deadline) { throw "$($s.Name) 等待端口超时。" }
            Start-Sleep -Milliseconds 400
        } until (Test-LocalPort $s.Port)
    }
    Show-LocalStatus
} catch {
    foreach ($p in $started.Values) {
        if (-not $p.HasExited) { Stop-Process -InputObject $p -ErrorAction SilentlyContinue }
    }
    throw "$($_.Exception.Message) 请检查 $logs 下的 .log 和 .err.log。"
}
