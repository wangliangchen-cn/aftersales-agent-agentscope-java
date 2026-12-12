param(
    [string]$BaseUrl = 'http://127.0.0.1:8081'
)

$ErrorActionPreference = 'Stop'
$credentialsPath = Join-Path (Split-Path -Parent $PSScriptRoot) 'data/demo-accounts.md'
if (-not (Test-Path -LiteralPath $credentialsPath)) {
    throw "找不到本地测试账号文件: $credentialsPath"
}

$rows = @([System.IO.File]::ReadAllLines($credentialsPath, [System.Text.Encoding]::UTF8) |
    Select-Object -Skip 2 | ForEach-Object {
        $cells = $_.Split('|')
        if ($cells.Count -ne 6) { throw '测试账号文件格式错误' }
        [pscustomobject]@{
            AccountId = $cells[1].Trim()
            AccountType = $cells[2].Trim()
            Password = $cells[4].Trim()
        }
    })

$verified = 0
foreach ($row in $rows) {
    $session = New-Object Microsoft.PowerShell.Commands.WebRequestSession
    $body = @{ accountId = $row.AccountId; password = $row.Password } | ConvertTo-Json -Compress
    $bytes = [System.Text.Encoding]::UTF8.GetBytes($body)
    $loginParams = @{
        Uri = "$BaseUrl/api/auth/login"
        Method = 'Post'
        ContentType = 'application/json; charset=utf-8'
        Body = $bytes
        WebSession = $session
    }
    $login = Invoke-RestMethod @loginParams
    $me = Invoke-RestMethod -Uri "$BaseUrl/api/auth/me" -Method Get -WebSession $session
    if ($login.accountId -ne $row.AccountId -or $me.accountId -ne $row.AccountId -or
            $me.accountType -ne $row.AccountType) {
        throw "登录或会话身份不一致: $($row.AccountId)"
    }
    Invoke-RestMethod -Uri "$BaseUrl/api/auth/logout" -Method Post -WebSession $session | Out-Null
    $verified++
}

try {
    Invoke-RestMethod -Uri "$BaseUrl/api/auth/me" -Method Get -WebSession $session | Out-Null
    throw '退出后仍可查看登录身份'
} catch {
    if ($null -eq $_.Exception.Response -or
            [int]$_.Exception.Response.StatusCode -ne 401) {
        throw
    }
}

"verified_accounts=$verified customers=$(@($rows | Where-Object AccountType -eq 'CUSTOMER').Count) admins=$(@($rows | Where-Object AccountType -eq 'ADMIN').Count) logout_me_status=401"
