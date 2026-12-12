---
document_id: "POL-ACCOUNT-PERMISSIONS"
title: "成员邀请与权限政策"
version: "1.0.0"
status: "active"
effective_from: "2026-12-01"
effective_to: null
tenant_scope: ["*"]
product_scope: ["core-saas"]
category: "账号"
data_kind: "simulation"
---

# 成员邀请与权限政策

## PERM-001 邀请成员

租户管理员可以在控制台的“成员管理”页面邀请新成员，并为其选择初始角色。邀请邮件未送达时，先检查邮箱拼写和企业邮件拦截，再由管理员重新发送邀请。

## PERM-002 修改角色

只有具备成员管理权限的管理员可以修改其他成员的角色。普通成员应联系本租户管理员提出申请；客服机器人不能代替管理员授予权限。

## PERM-003 权限异常排查

当用户看不到某个功能时，先确认登录的是正确租户，并由管理员核对该用户当前角色及功能授权。机器人不能仅凭报错截图断定是平台故障。
