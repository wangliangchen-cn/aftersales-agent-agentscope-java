param(
    [string]$BaseUrl = 'http://127.0.0.1:8081'
)

$ErrorActionPreference = 'Stop'
$credentialsPath = Join-Path (Split-Path -Parent $PSScriptRoot) 'data/demo-accounts.md'
$lines = [System.IO.File]::ReadAllLines($credentialsPath, [System.Text.Encoding]::UTF8)

function Get-Password([string]$accountId) {
    foreach ($line in ($lines | Select-Object -Skip 2)) {
        $cells = $line.Split('|')
        if ($cells[1].Trim() -eq $accountId) { return $cells[4].Trim() }
    }
    throw "测试账号不存在: $accountId"
}

function New-LoginSession([string]$accountId) {
    $session = New-Object Microsoft.PowerShell.Commands.WebRequestSession
    $body = @{ accountId = $accountId; password = (Get-Password $accountId) } |
        ConvertTo-Json -Compress
    $params = @{
        Uri = "$BaseUrl/api/auth/login"
        Method = 'Post'
        ContentType = 'application/json; charset=utf-8'
        Body = [System.Text.Encoding]::UTF8.GetBytes($body)
        WebSession = $session
    }
    $login = Invoke-RestMethod @params
    if ($login.accountId -ne $accountId) { throw "登录身份不匹配: $accountId" }
    return $session
}

function Get-HttpStatus([string]$uri, $session) {
    try {
        Invoke-RestMethod -Uri $uri -Method Get -WebSession $session | Out-Null
        return 200
    } catch {
        if ($null -eq $_.Exception.Response) { throw }
        return [int]$_.Exception.Response.StatusCode
    }
}

$anonymous = New-Object Microsoft.PowerShell.Commands.WebRequestSession
$anonymousStatus = Get-HttpStatus "$BaseUrl/api/orders" $anonymous
if ($anonymousStatus -ne 401) { throw "未登录查询应返回 401，实际为 $anonymousStatus" }

$buyer = New-LoginSession 'CUST-001'
$buyerOrders = Invoke-RestMethod -Uri "$BaseUrl/api/orders" -WebSession $buyer
if ($buyerOrders.total -ne 3 -or @($buyerOrders.items | Where-Object customerId -ne 'CUST-001').Count -ne 0) {
    throw '买家一的订单列表越权或数量错误'
}
$spoofedOrders = Invoke-RestMethod -Uri "$BaseUrl/api/orders?customerId=CUST-002" -WebSession $buyer
if ($spoofedOrders.total -ne 3 -or
        @($spoofedOrders.items | Where-Object customerId -ne 'CUST-001').Count -ne 0) {
    throw '请求自报 customerId 不应改变买家可见范围'
}
$ownStatus = Get-HttpStatus "$BaseUrl/api/orders/TXN-0001" $buyer
$otherStatus = Get-HttpStatus "$BaseUrl/api/orders/TXN-0004" $buyer
if ($ownStatus -ne 200 -or $otherStatus -ne 404) { throw '买家一的订单详情隔离失败' }
$buyerAdminStatus = Get-HttpStatus "$BaseUrl/api/admin/snapshot" $buyer
if ($buyerAdminStatus -ne 403) { throw '普通买家不应查看管理员全量数据' }

$emptyBuyer = New-LoginSession 'CUST-005'
$emptyOrders = Invoke-RestMethod -Uri "$BaseUrl/api/orders" -WebSession $emptyBuyer
if ($emptyOrders.total -ne 0 -or @($emptyOrders.items).Count -ne 0) {
    throw '无交易买家的订单列表应为空'
}

$admin = New-LoginSession 'ADMIN-001'
$adminOrders = Invoke-RestMethod -Uri "$BaseUrl/api/orders" -WebSession $admin
$adminStatus = Get-HttpStatus "$BaseUrl/api/orders/TXN-0004" $admin
if ($adminOrders.total -ne 18 -or $adminStatus -ne 200) {
    throw '管理员订单查询结果错误'
}
$snapshot = Invoke-RestMethod -Uri "$BaseUrl/api/admin/snapshot" -WebSession $admin
if ($snapshot.categories.Count -ne 10 -or $snapshot.products.Count -ne 500 -or
        $snapshot.customers.Count -ne 10 -or $snapshot.transactions.Count -ne 18) {
    throw '管理员全量只读数据数量错误'
}
Invoke-RestMethod -Uri "$BaseUrl/api/auth/logout" -Method Post -WebSession $admin | Out-Null
$afterLogout = Get-HttpStatus "$BaseUrl/api/orders" $admin
if ($afterLogout -ne 401) { throw '退出后仍可查看订单' }

"anonymous=401 buyer_orders=3 buyer_other_order=404 buyer_admin=403 empty_buyer_orders=0 admin_orders=18 admin_products=500 after_logout=401"
