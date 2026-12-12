---
document_id: "POL-MARKET-INVOICE"
title: "商城订单发票咨询政策"
version: "1.0.0"
status: "active"
effective_from: "2026-12-01"
effective_to: null
tenant_scope: ["*"]
product_scope: ["marketplace"]
category: "订单与支付"
data_kind: "simulation"
---

# 商城订单发票咨询政策

## MINV-001 申请或查询发票

用户申请电子发票或查询发票时，应提供自己的订单号，并由人工核对订单支付与开票记录后说明办理方式。当前模拟数据库没有发票表或开票接口，机器人不得声称已开票、可下载发票或给出确定开票时间。

## MINV-002 发票信息更正

发票抬头、税号或接收方式需要更正时，收集订单号与需要更正的项目，交人工核对当前开票状态。不得承诺已经修改、一定可以重开或自动作废原发票。

## MINV-003 发票与退款

如果问题的重点是退货或退款，归入“售后与退款”；发票相关处理需要与退款状态一起由人工核对，不能仅凭发票存在与否判断退款资格。
