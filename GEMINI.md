# 「白泽」项目 Agent 工作规则（Workspace Rules）

## 1. 数据库 SQL 自动执行规则（强制）

- 每次生成或修改 SQL / Flyway 迁移脚本（`baize-backend/src/main/resources/db/migration/V*__*.sql`）后，**必须由 Agent 主动执行到目标数据库并验证生效，绝不要求用户自己手动执行 SQL**。
- **执行优先级**：优先通过已挂载的目标库 MCP 工具执行；若当前环境尚未配置该库的 MCP（例如本地 PostgreSQL `baize_platform`），则通过 Flyway / JDBC 直接执行到数据库（确保同步记录 `flyway_schema_history`），执行后查询验证建表与数据行数再汇报。
- 详细规则见 `.agents/rules/sql-auto-execute.md`。

## 2. 项目工程与安全约束

- 本地数据库密码与大模型 API Key 仅存放于受 `.gitignore` 忽略的 `baize-backend/src/main/resources/application-local.yml`，严禁提交至 Git。
- 后端默认使用 JDK 17（本地路径 `C:\Users\USER\.jdks\ms-17.0.19`）与 Maven 构建；前端弹框统一使用 `.modal-scrim` + 纯白高对比度 `.glass-modal`，禁止使用非法 Tailwind 透明度修饰符（如 `/97`）。
- **前端 UI 统一规范（强制）**：所有前端页面与组件新增/重构必须严格遵循项目根目录 [DESIGN.md](./DESIGN.md)（Crisp Enterprise Precision：中性白底 + 1px 细边框 + 单一企业蓝主色 `#1D4ED8` + 统一 `12px/10px/8px/6px` 圆角层级 + 禁止毛玻璃叠毛玻璃与彩虹标签轰炸）。
