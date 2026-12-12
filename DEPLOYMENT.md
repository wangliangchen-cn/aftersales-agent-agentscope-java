# Railway 部署与运维

## 架构

`cloud` 配置使用 Railway Java 服务、PostgreSQL 和 Redis。PostgreSQL 保存商品、订单、账号密码摘要、政策问答历史；Redis 保存跨实例登录会话、账号对话锁和登录限流计数。Java 服务可无状态扩容。退款仅生成转人工答复，不会执行资金操作。

云端首次启动会在 PostgreSQL 建表并导入 500 件商品、18 条模拟交易和 11 个测试账号。后续重启不会重置这些数据。云端数据库与本机 H2 是两套独立数据；本机既有聊天记录不会自动迁移。

## 部署前

1. 在本机执行 `./work/Rotate-CloudCredentials.ps1`。生成的 `data/cloud-bootstrap-credentials-rotated.json` 是首次建库用的 11 个独立密码；`data/cloud-account-list-rotated.md` 供本机查看。两者均被 Git 忽略。`target/railway-vars-rotated.json` 可导入 Railway Raw Editor，其中不包含 DeepSeek Key。不要将这些文件内容贴到聊天中。
2. 在 Railway 新建项目，添加 PostgreSQL 和 Redis 服务，数据库保持私有网络访问。
3. 从私有 GitHub 仓库创建应用服务，根目录使用仓库根目录；仓库内的 `Dockerfile` 构建 `cloud` Maven profile。

## 应用服务变量

变量右侧的服务名以 Railway 项目内实际名称为准。跨服务引用语法见 [Railway Variables](https://docs.railway.com/variables)。

| 变量 | 值 |
| --- | --- |
| `SPRING_PROFILES_ACTIVE` | `cloud`（Dockerfile 也会设置） |
| `JDBC_DATABASE_URL` | `jdbc:postgresql://${{Postgres.PGHOST}}:${{Postgres.PGPORT}}/${{Postgres.PGDATABASE}}` |
| `DB_USER` | `${{Postgres.PGUSER}}` |
| `DB_PASSWORD` | `${{Postgres.PGPASSWORD}}` |
| `REDIS_URL` | `${{Redis.REDIS_URL}}` |
| `DEEPSEEK_API_KEY` | 新生成的 DeepSeek API Key，直接在 Railway 中填写；设为 sealed variable |
| `AFTERSALES_BOOTSTRAP_CREDENTIALS_JSON` | `data/cloud-bootstrap-credentials-rotated.json` 的全部 JSON 内容；设为 sealed variable |

首次启动成功后可以从 Railway 删除 `AFTERSALES_BOOTSTRAP_CREDENTIALS_JSON`，账号密码摘要已保存在 PostgreSQL。不要删除本机账号清单，否则无法用初始密码登录。若以后要改密码，需要增加正式的密码重置流程；修改初始变量不会覆盖现有账号。已在对话中暴露的旧 DeepSeek Key 必须在 DeepSeek 控制台撤销，不能部署到云端。

## 上线检查

1. 应用服务配置健康检查路径 `/actuator/health`，确认返回 `UP`。
2. 生成 Railway 公网 HTTPS 域名，打开网页，使用 `data/cloud-account-list-rotated.md` 中的一个测试账号登录。
3. 分别查看自己订单、跨账号不可见订单、连续追问、刷新后历史恢复、另一个账号历史隔离。
4. 验证 Redis 重启或 Java 实例重启后的登录状态，并监控 PostgreSQL、Redis 与应用的 CPU、内存和请求延迟。

## 当前边界

这些账号与交易是模拟数据，不能作为真实电商运营系统的身份源。管理员账号可读取全部模拟数据，应只向可信人员分发。实际退款、人工工单接单、真实支付与物流集成仍未启用。公网使用前应配置 Railway 数据库备份与成本预算；试用额度和价格以控制台为准。
