param(
    [string]$BaseUrl = 'http://127.0.0.1:8081'
)

$ErrorActionPreference = 'Stop'
$handoffReason = '退款相关问题需要人工核对订单、售后申请和支付流水；当前机器人不会发起退款或承诺到账时间'
$cases = @(
    @{ Question = '我要申请退款'; Category = '售后与退款'; Refund = $true },
    @{ Question = '取消订单后钱没到账'; Category = '售后与退款'; Refund = $true },
    @{ Question = '退货后能退多少钱'; Category = '售后与退款'; Refund = $true },
    @{ Question = '我上周买的鞋想退货'; Category = '售后与退款'; Refund = $false },
    @{ Question = '退款按钮点击后页面报错'; Category = '系统故障'; Refund = $false }
)

foreach ($case in $cases) {
    $body = @{ question = $case.Question } | ConvertTo-Json -Compress
    $params = @{
        Uri = "$BaseUrl/api/tickets/answer"
        Method = 'Post'
        ContentType = 'application/json; charset=utf-8'
        Body = [System.Text.Encoding]::UTF8.GetBytes($body)
        TimeoutSec = 120
    }
    $result = Invoke-RestMethod @params
    $answer = $result.result
    if ($answer.category -ne $case.Category) {
        throw "类别不符合预期: $($case.Question) -> $($answer.category)"
    }
    if ($case.Refund) {
        if ($answer.status -ne '转人工' -or $null -ne $answer.answer -or
                $answer.reason -ne $handoffReason) {
            throw "退款问题未按临时规则转人工: $($case.Question)"
        }
    } elseif ($answer.reason -eq $handoffReason) {
        throw "非退款问题误触发退款分流: $($case.Question)"
    }
    [pscustomobject]@{
        question = $case.Question
        category = $answer.category
        status = $answer.status
        refundHandoff = ($answer.reason -eq $handoffReason)
    } | ConvertTo-Json -Compress
}
