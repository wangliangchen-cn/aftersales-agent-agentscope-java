$ErrorActionPreference = 'Stop'
$project = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$folder = Join-Path $project 'data'
New-Item -ItemType Directory -Path $folder -Force | Out-Null
$jsonFile = Join-Path $folder 'cloud-bootstrap-credentials.json'
$accountFile = Join-Path $folder 'cloud-account-list.md'
if ((Test-Path -LiteralPath $jsonFile) -or (Test-Path -LiteralPath $accountFile)) {
    throw '云端初始凭据文件已存在。为避免覆盖现有密码，本脚本不会重复生成。'
}
$accounts = [ordered]@{}
foreach ($index in 1..10) {
    $id = 'CUST-{0:D3}' -f $index
    $accounts[$id] = [Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(24))
}
$accounts['ADMIN-001'] = [Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(24))
$accounts | ConvertTo-Json -Depth 3 | Set-Content -LiteralPath $jsonFile -Encoding utf8
$rows = @('# 云端初始测试账号', '', '| 账号 ID | 初始密码 |', '| --- | --- |')
foreach ($id in $accounts.Keys) { $rows += "| $id | $($accounts[$id]) |" }
$rows | Set-Content -LiteralPath $accountFile -Encoding utf8
Write-Host '已在 data/ 生成云端初始凭据 JSON 和账号清单。文件被 .gitignore 排除；不要提交或公开。'
