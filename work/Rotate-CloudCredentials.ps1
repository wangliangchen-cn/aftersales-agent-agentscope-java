$ErrorActionPreference = 'Stop'
$project = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$data = Join-Path $project 'data'
$target = Join-Path $project 'target'
New-Item -ItemType Directory -Path $data -Force | Out-Null
New-Item -ItemType Directory -Path $target -Force | Out-Null

$accounts = [ordered]@{}
foreach ($index in 1..10) {
    $accounts[('CUST-{0:D3}' -f $index)] = [Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(24))
}
$accounts['ADMIN-001'] = [Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(24))

$credentials = Join-Path $data 'cloud-bootstrap-credentials-rotated.json'
$accountList = Join-Path $data 'cloud-account-list-rotated.md'
$railway = Join-Path $target 'railway-vars-rotated.json'
if ((Test-Path $credentials) -or (Test-Path $accountList) -or (Test-Path $railway)) {
    throw '轮换文件已存在；为防止误覆盖，本脚本不会重复生成。'
}

$accounts | ConvertTo-Json -Depth 3 | Set-Content -LiteralPath $credentials -Encoding utf8
$rows = @('# 云端初始测试账号（轮换后）', '', '| 账号 ID | 初始密码 |', '| --- | --- |')
foreach ($id in $accounts.Keys) { $rows += "| $id | $($accounts[$id]) |" }
$rows | Set-Content -LiteralPath $accountList -Encoding utf8

$vars = [ordered]@{
    SPRING_PROFILES_ACTIVE = 'cloud'
    JDBC_DATABASE_URL = 'jdbc:postgresql://${{Postgres.PGHOST}}:${{Postgres.PGPORT}}/${{Postgres.PGDATABASE}}'
    DB_USER = '${{Postgres.PGUSER}}'
    DB_PASSWORD = '${{Postgres.PGPASSWORD}}'
    REDIS_URL = '${{Redis.REDIS_URL}}'
    AFTERSALES_BOOTSTRAP_CREDENTIALS_JSON = ($accounts | ConvertTo-Json -Compress -Depth 3)
}
$vars | ConvertTo-Json -Depth 4 | Set-Content -LiteralPath $railway -Encoding utf8
Write-Host '已生成 11 个新测试密码和 Railway 变量导入文件；输出不包含 API Key。'
