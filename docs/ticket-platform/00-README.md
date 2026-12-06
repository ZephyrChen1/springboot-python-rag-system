# 客服工单平台 · 设计文档索引

> 这套文档是**开工前的约定**，不是实现说明。所有规则先在这里定死，代码照着写；
> 写代码过程中如果发现规则有问题，**先改这里，再改代码**。

## 文档清单

| 文件 | 内容 | 什么时候看 |
|---|---|---|
| `01-业务规则.md` | 角色、闭环、SLA、分配、可见性、什么算解决 | 每次不确定"这个行为对不对"时 |
| `02-数据模型.md` | 表关系、字段语义、索引理由 | 建表前、加字段前 |
| `ER图.md` | 12 张表的实体关系图（Mermaid，GitHub / Typora 可直接渲染） | 讲项目结构、面试前 |
| `03-建表脚本.md` | DDL 在哪、怎么加一版迁移 | 改表时 |
| `computer-biz-service/src/main/resources/db/migration/` | 可执行的 DDL（V1 基线 / V2 工单域 / V3 演示数据） | 建表时、改表时 |
| `04-接口清单.md` | 17 个接口的路径/入参/返回/权限/错误码 | 写 Controller 前 |
| `05-状态机与并发.md` | 流转表、非法流转、并发保护写法 | 写 Service 前 |
| `06-AI决策点与评测.md` | 分流阈值、知识闸门、评测集 | 写 AI 侧、写简历前 |
| `07-里程碑与验收.md` | 三期计划、验收清单、演示脚本 | 每周自查 |

## 全局约定

### 路径与版本
- 统一前缀 `/api`，与现有前端代理一致（`/api` → 8080）。
- 不加版本号；字段演进靠"只加不改"。

### 分页
```
?page=1&size=20     默认 size=20，上限 100
返回：{ items: [], total: 0, page: 1, size: 20 }
```
`total` 用 `COUNT(*)` 单独查，不做窗口函数（数据量小，简单优先）。

### 时间
- 全部 `DATETIME(3)`，Java 侧 `LocalDateTime`，不做时区转换（与现有 schema 一致）。
- 对外 JSON 用 `yyyy-MM-dd HH:mm:ss`。

### 错误码（统一返回体）
```json
{ "code": "TICKET_STATE_CONFLICT", "message": "工单状态已变更，请刷新后重试", "traceId": "..." }
```

| code | HTTP | 含义 |
|---|---|---|
| `TICKET_NOT_FOUND` | 404 | 单号不存在 |
| `TICKET_STATE_CONFLICT` | 409 | 状态已变（并发或非法流转） |
| `TICKET_FORBIDDEN` | 403 | 无权操作该工单 |
| `TICKET_DUPLICATE` | 409 | client_token 重复（幂等命中，返回原单） |
| `TICKET_INVALID_TRANSITION` | 422 | 当前状态下不允许该动作 |
| `AGENT_NOT_AVAILABLE` | 409 | 目标客服不在线或已满负载 |
| `KB_CANDIDATE_INVALID` | 422 | 知识候选缺少引用 |

### 命名
- 表名/字段：snake_case，与现有 `schema.sql` 一致。
- Java：`TicketController` / `TicketService` / `TicketMapper`。
- 单号格式：`TK` + `yyyyMMdd` + 4 位序号，例如 `TK202611280001`。

### 三条硬约束
1. **身份只在 Java 层认证**，Python 侧只信任 Java 传过来的 `userId` / `role`。
2. **Python 不做业务写**，只做检索与生成；业务状态一律落 MySQL。
3. **任何跨表写操作必须在同一事务里**，包括状态更新 + 事件流水。
