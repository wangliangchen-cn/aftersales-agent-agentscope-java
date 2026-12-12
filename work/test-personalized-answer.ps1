param(
    [string]$BaseUrl = 'http://127.0.0.1:8081'
)

$ErrorActionPreference = 'Stop'
$credentialsPath = Join-Path (Split-Path -Parent $PSScriptRoot) 'data/demo-accounts.md'
$buyerLine = [System.IO.File]::ReadAllLines($credentialsPath, [System.Text.Encoding]::UTF8) |
    Where-Object { $_ -match '^\| CUST-001 \|' } | Select-Object -First 1
if ($null -eq $buyerLine) { throw '找不到 CUST-001 测试账号' }
$password = $buyerLine.Split('|')[4].Trim()
$session = New-Object Microsoft.PowerShell.Commands.WebRequestSession
$loginBody = @{ accountId = 'CUST-001'; password = $password } | ConvertTo-Json -Compress
$loginParams = @{
    Uri = "$BaseUrl/api/auth/login"
    Method = 'Post'
    ContentType = 'application/json; charset=utf-8'
    Body = [System.Text.Encoding]::UTF8.GetBytes($loginBody)
    WebSession = $session
}
Invoke-RestMethod @loginParams | Out-Null

function Post-Answer($body, $webSession) {
    $json = $body | ConvertTo-Json -Compress
    $params = @{
        Uri = "$BaseUrl/api/tickets/answer"
        Method = 'Post'
        ContentType = 'application/json; charset=utf-8'
        Body = [System.Text.Encoding]::UTF8.GetBytes($json)
        WebSession = $webSession
        TimeoutSec = 120
    }
    try {
        $result = Invoke-RestMethod @params
        return [pscustomobject]@{ HttpStatus = 200; Result = $result.result }
    } catch {
        if ($null -eq $_.Exception.Response) { throw }
        return [pscustomobject]@{ HttpStatus = [int]$_.Exception.Response.StatusCode; Result = $null }
    }
}

$anonymous = New-Object Microsoft.PowerShell.Commands.WebRequestSession
$anonymousResult = Post-Answer @{
    question = '这笔订单现在是已支付还是待支付？'
    transactionId = 'TXN-0001'
} $anonymous
$foreignResult = Post-Answer @{
    question = '这笔订单现在是已支付还是待支付？'
    transactionId = 'TXN-0004'
} $session
$missingIdField = Post-Answer @{
    question = 'TXN-0001 现在是已支付还是待支付？'
} $session
$mismatchedId = Post-Answer @{
    question = 'TXN-0004 现在是已支付还是待支付？'
    transactionId = 'TXN-0001'
} $session

if ($anonymousResult.HttpStatus -ne 401 -or $foreignResult.HttpStatus -ne 404 -or
        $missingIdField.HttpStatus -ne 400 -or $mismatchedId.HttpStatus -ne 400) {
    throw '交易号身份和请求边界测试未通过'
}

$ownResult = Post-Answer @{
    question = '这笔订单现在是已支付还是待支付？'
    transactionId = 'TXN-0001'
} $session
if ($ownResult.HttpStatus -ne 200) { throw '本人交易回答请求未成功' }
$r = $ownResult.Result
$policyRefs = @($r.citations | ForEach-Object { "$($_.documentId)@$($_.version)#$($_.paragraphId)" })
$transactionRefs = @($r.transactionCitations | ForEach-Object { $_.transactionId })
if ($r.status -eq '已回答' -and
        ($policyRefs.Count -eq 0 -or $transactionRefs.Count -ne 1 -or
        $transactionRefs[0] -ne 'TXN-0001')) {
    throw '已回答但缺少正确的政策或交易引用'
}

[pscustomobject]@{
    anonymous = $anonymousResult.HttpStatus
    foreignOrder = $foreignResult.HttpStatus
    missingTransactionField = $missingIdField.HttpStatus
    mismatchedTransaction = $mismatchedId.HttpStatus
    ownHttpStatus = $ownResult.HttpStatus
    ownStatus = $r.status
    category = $r.category
    answer = $r.answer
    policyCitations = $policyRefs
    transactionCitations = $transactionRefs
    reason = $r.reason
} | ConvertTo-Json -Depth 6

Invoke-RestMethod -Uri "$BaseUrl/api/auth/logout" -Method Post -WebSession $session | Out-Null
