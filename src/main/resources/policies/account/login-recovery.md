---
document_id: "POL-ACCOUNT-LOGIN"
title: "登录与身份验证政策"
version: "1.0.0"
status: "active"
effective_from: "2026-12-01"
effective_to: null
tenant_scope: ["*"]
product_scope: ["core-saas"]
category: "账号"
data_kind: "simulation"
---

# 登录与身份验证政策

## LOGIN-001 忘记密码

用户可以在登录页面选择“忘记密码”，使用已验证的工作邮箱申请重置链接。重置链接仅发送至账号绑定邮箱，客服不会索取当前密码。

## LOGIN-002 收不到重置邮件

先检查邮箱地址是否与账号绑定、垃圾邮件目录及企业邮件拦截规则。仍未收到时，提交租户 ID 和账号邮箱，由人工客服排查；机器人不能绕过邮箱验证直接重置密码。

## LOGIN-003 多因素验证设备丢失

无法使用原多因素验证设备时，用户应通过租户管理员发起身份核验工单。验证方式与恢复权限由人工审核决定；客服机器人不得要求用户提供一次性验证码或备用码。
