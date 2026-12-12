# 商城售后 Agent（MVP）

基于 JDK 17、Spring Boot 4 和 AgentScope Java 2.0.5 的售后咨询服务。它先判断问题是否属于商城售后，再把售后问题分为五类；随后 ReActAgent 自主调用只读工具检索政策、本人订单或商品，生成带来源的回答。天气等范围外话题会收到服务范围说明，不作为工单转人工。明确的退款诉求目前返回“转人工”，不会执行退款。

每轮 ReAct 最多调用 5 次工具，整个对话处理限时 90 秒。工具注册表只开放 `search_policy`、`list_my_orders`、`get_my_order`、`search_product`。AgentScope 从工具注解生成参数 JSON Schema；工具入口继续验证字段格式、长度和账号权限。账号身份由登录会话注入，不接受模型传入。模型请求和只读查询仅在暂时性故障时重试，共享最多 3 次重试预算；查询失败或缺少有效政策引用时转人工，不编造核验结果。

## 运行

1. 安装 JDK 17，在当前 PowerShell 中设置 `DEEPSEEK_API_KEY`。不要把 Key 写入代码或配置文件。
2. 停止 IDEA 中运行的应用，断开 DBeaver 对本地 H2 数据库的连接。
3. 在此目录执行 `./work/start-local.ps1`。脚本会运行现有测试、打包并启动 JAR；按 Ctrl+C 停止。
4. 浏览器打开 `http://127.0.0.1:8081/` 使用售后网页；访问 `http://127.0.0.1:8081/actuator/health` 可确认状态为 `UP`。

持久化数据库和本机测试账号文件位于 `data/`，不会因重启恢复初始样本。更多命令与指标说明见[本机部署与监控](docs/本机部署与监控.md)。

网页是连续对话界面：直接输入问题，信息不足时客服会追问；侧栏保留测试账号登录和当前账号可查询的订单。点击订单会把订单号放入输入框，也可以自行描述商品。回答中可以展开政策段落与已核验的交易来源。普通聊天消息不展示请求编号；服务端仍为每次发送生成编号供排查。

网页使用 `POST /api/chat/send` 和 `GET /api/chat/history`。已登录账号的对话及待补充问题写入 `data/aftersales-shop.mv.db`，再次登录会恢复；较早消息可在页面顶部继续加载。访客对话只保存在当前 HTTP 会话中，登录时并入该账号历史。原有的单次问答接口 `POST /api/tickets/classify`、`POST /api/tickets/answer` 仍可使用；其他接口包括 `POST /api/auth/login`、`GET /api/orders`。具体订单信息只会从当前登录账号有权查询的记录读取。退款的“转人工”只是接口状态，不代表人工客服已经接单。详见[终版设计与生产迁移](docs/终版设计与生产迁移.md)。

## Railway 云端配置

云端使用 PostgreSQL 保存数据及对话历史，Redis 保存共享会话、登录限流和同账号对话锁。云端仅允许登录用户发送售后咨询，旧的 `/api/tickets/*` 演示接口在 `cloud` 配置下不启用。完整变量与检查步骤见 [Railway 部署与运维](DEPLOYMENT.md)。本机 H2 数据不会自动复制到云端。

## 线上测试账号

打开 [线上演示页面](https://aftersales-web-production.up.railway.app/) 后，可使用以下十个普通买家账号登录。商品、订单和账号均为模拟数据；每个账号只能查看自己有权查询的订单，对话历史分别保存。公开演示密码可能会轮换。请勿将真实个人信息输入演示环境。

| 账号 ID | 测试密码 | 说明 |
| --- | --- | --- |
| CUST-001 | iGuUjqDNQ3whfODSV+hkOBm1qvr9WJ3a | 买家测试账号 |
| CUST-002 | d4GTmgcnZts/icmItu8dHa0SF7acFpj1 | 买家测试账号 |
| CUST-003 | XxLtajXE8lDZ25a8Iwdkr+QJxK/DVfD2 | 买家测试账号 |
| CUST-004 | CTsPMIxY+0oEn1Be6hYetizfNno1d/5w | 买家测试账号 |
| CUST-005 | jesxrrQdavE1a+yodrkfPaZLJ7hGalZs | 无订单买家 |
| CUST-006 | uYfBPZs1U92/Lzq7E3+GLXpMWABgtGLW | 买家测试账号 |
| CUST-007 | LgbpQP5wNMes7kU4Uwa2bPVQp1p2Hqwb | 买家测试账号 |
| CUST-008 | iCEaR80V/LzdVGqaMMFEeEnedmnLkLkL | 买家测试账号 |
| CUST-009 | azMqp9CUDLHUICoL2AGIT5uTxsHmpNv/ | 买家测试账号 |
| CUST-010 | HfTJJuqbINfTGmHYkp58EEKhx+bBUD2u | 无订单买家 |

管理员 `ADMIN-001` 的密码不在公开仓库发布。以上密码仅适用于线上演示；本机 H2 首次启动时会随机生成另一组密码，保存在被 Git 忽略的 `data/demo-accounts.md`。
