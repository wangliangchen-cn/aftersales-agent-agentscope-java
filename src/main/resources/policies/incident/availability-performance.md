---
document_id: "POL-INCIDENT-AVAILABILITY"
title: "服务不可用与性能异常政策"
version: "1.0.0"
status: "active"
effective_from: "2026-12-01"
effective_to: null
tenant_scope: ["*"]
product_scope: ["core-saas"]
category: "故障"
data_kind: "simulation"
---

# 服务不可用与性能异常政策

## AVAIL-001 无法访问服务

无法打开控制台时，先确认本租户的其他成员是否也受影响，并检查企业网络、浏览器和服务状态页。若多人持续无法访问，应提交故障工单，说明租户 ID、开始时间、地区和错误提示。

## AVAIL-002 页面或接口响应缓慢

性能异常工单应记录受影响页面或接口、发生时段、网络地区、典型请求 ID 和大致响应时间。客服机器人不能根据主观“很慢”直接给出根因或恢复时间。

## AVAIL-003 恢复通知

故障恢复情况以服务状态页或人工客服的确认通知为准。机器人不能在没有实时监控证据时宣称故障已修复。
