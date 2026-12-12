param(
    [switch]$SkipBuild
)

$ErrorActionPreference = 'Stop'
$projectDir = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$jar = Join-Path $projectDir 'target/aftersales-agent-0.0.1-SNAPSHOT.jar'

if ([string]::IsNullOrWhiteSpace($env:DEEPSEEK_API_KEY)) {
    throw '当前 PowerShell 没有 DEEPSEEK_API_KEY。请在当前终端设置环境变量后重试；不要写入项目文件。'
}
if (Get-NetTCPConnection -LocalAddress '127.0.0.1' -LocalPort 8081 -State Listen -ErrorAction SilentlyContinue) {
    throw '127.0.0.1:8081 已被占用。请先停止 IDEA 中运行的应用。'
}

Push-Location $projectDir
try {
    New-Item -ItemType Directory -Path 'data' -Force | Out-Null
    if (-not $SkipBuild) {
        & (Join-Path $projectDir 'mvnw.cmd') -q package
        if ($LASTEXITCODE -ne 0) {
            throw "Maven 构建或测试失败，退出代码：$LASTEXITCODE"
        }
    }
    if (-not (Test-Path -LiteralPath $jar)) {
        throw "找不到可运行 JAR：$jar；请先不带 -SkipBuild 执行。"
    }
    Write-Host '启动售后 Agent：http://127.0.0.1:8081'
    Write-Host '健康检查：http://127.0.0.1:8081/actuator/health'
    Write-Host '按 Ctrl+C 停止。'
    & java -jar $jar
    if ($LASTEXITCODE -ne 0) {
        throw "应用退出，代码：$LASTEXITCODE。若数据库被占用，请断开 DBeaver。"
    }
} finally {
    Pop-Location
}
