#Requires -Version 7.4
# Windows x64 本地开发工具。只准备依赖，不启动任何服务，不接收商城或大模型密钥。
[CmdletBinding()]
param(
    [string]$RuntimeDir = (Join-Path $PSScriptRoot '../../../joymall-vector-runtime'),
    [string]$Python = 'python'
)

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
if (-not $IsWindows -or [Runtime.InteropServices.RuntimeInformation]::OSArchitecture -ne 'X64') {
    throw '此脚本仅支持 Windows x64'
}
$repo = (Resolve-Path "$PSScriptRoot/../..").Path
$root = [IO.Path]::GetFullPath($RuntimeDir, $PWD.Path).TrimEnd('\')
if ($root -eq $repo -or $root.StartsWith("$repo\", [StringComparison]::OrdinalIgnoreCase)) {
    throw '请在仓库外选择独立的运行目录'
}
$null = New-Item -ItemType Directory -Force -Path "$root/model"

function Get-VerifiedAsset([string]$Uri, [string]$Name, [string]$Digest) {
    $target = Join-Path $root $Name
    if (-not (Test-Path -LiteralPath $target)) {
        Write-Host "正在下载 $Name"
        Invoke-WebRequest -Uri $Uri -OutFile "$target.part" -TimeoutSec 900
        if ((Get-FileHash -LiteralPath "$target.part" -Algorithm SHA256).Hash -ne $Digest) {
            throw "$Name 校验失败，停止安装"
        }
        Move-Item -LiteralPath "$target.part" -Destination $target
    }
    if ((Get-FileHash -LiteralPath $target -Algorithm SHA256).Hash -ne $Digest) {
        throw "$target 已存在但摘要不符。请检查文件或选择新的运行目录"
    }
}

$base = 'https://huggingface.co/Xenova/bge-m3/resolve/4de13258303883538bd53b696b452bf8099f0858'
Get-VerifiedAsset "$base/tokenizer.json" 'model/tokenizer.json' '6710678b12670bc442b99edc952c4d996ae309a7020c1fa0096dd245c2faf790'
Get-VerifiedAsset "$base/onnx/model_quantized.onnx" 'model/model_quantized.onnx' '0826f8c1ab9edf1801db86c61919d4d108e8bfc0b809ec823ad366882ff0b77d'
Get-VerifiedAsset 'https://github.com/qdrant/qdrant/releases/download/v1.21.0/qdrant-x86_64-pc-windows-msvc.zip' 'qdrant.zip' '204f52da70a6dc6b2efb8e28566a622c5cc5dad8b869578543d6c03c3677446a'
if (-not (Test-Path -LiteralPath "$root/qdrant/qdrant.exe")) {
    Expand-Archive -LiteralPath "$root/qdrant.zip" -DestinationPath "$root/qdrant"
}
if ((Get-FileHash -LiteralPath "$root/qdrant/qdrant.exe" -Algorithm SHA256).Hash -ne '25a791043ca1e075b7a26022e641b91b71c870acdc713a3fdb721ca158b5ce86') {
    throw 'Qdrant 程序摘要不符，请使用新的运行目录'
}
$venvPython = Join-Path $root '.venv/Scripts/python.exe'
if (-not (Test-Path -LiteralPath $venvPython)) {
    & $Python -m venv "$root/.venv"
    if ($LASTEXITCODE -ne 0) { throw '创建 Python 虚拟环境失败' }
}
& $venvPython -m pip install --disable-pip-version-check --only-binary=:all: -r "$PSScriptRoot/requirements.txt"
if ($LASTEXITCODE -ne 0) { throw '安装嵌入服务依赖失败' }
Write-Host "运行目录已就绪 $root"
