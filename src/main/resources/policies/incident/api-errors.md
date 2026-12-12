---
document_id: "POL-INCIDENT-API"
title: "API 错误排查政策"
version: "1.0.0"
status: "active"
effective_from: "2026-12-01"
effective_to: null
tenant_scope: ["*"]
product_scope: ["core-saas"]
category: "故障"
data_kind: "simulation"
---

# API 错误排查政策

## API-001 HTTP 429 限流

API 返回 HTTP 429 表示请求触及限流。客户端应优先遵循响应中的 Retry-After 指示，并降低并发或请求频率；没有该指示时使用带抖动的指数退避。机器人不能承诺提高租户限额。

## API-002 HTTP 5xx 错误

API 持续返回 HTTP 5xx 时，记录请求 ID、接口路径、发生时间和可复现步骤，然后提交故障工单。不要在工单中发送访问令牌、密码或完整敏感业务数据。

## API-003 工单分级所需信息

故障工单至少应提供租户 ID、受影响接口、开始时间、错误码、请求 ID 和影响范围。缺少这些信息时先请用户补充；机器人不得仅凭单次报错宣称全站故障。
