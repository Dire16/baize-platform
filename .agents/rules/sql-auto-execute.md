---
trigger: always_on
description: 生成数据库变更或迁移 SQL 后，必须由 Agent 主动通过 MCP（或 Flyway/JDBC 兜底）执行到目标数据库并验证结果，绝不让用户手动执行 SQL。
---

# 数据库 SQL 自动执行规范

1. **生成即执行，禁止甩给用户手动执行**：
   - 凡是新增或修改 DDL / DML / Flyway 迁移脚本（如 `baize-backend/src/main/resources/db/migration/V*__*.sql`），生成完毕后 **必须立即执行到目标数据库** 并验证表结构与初始数据已生效，禁止只生成文件让用户自己去执行。
2. **执行通道优先级**：
   - **第一优先（MCP）**：若当前环境已挂载目标数据库对应的 MCP Server（例如 `postgres_baize` 或其他对应库的数据库 MCP），优先通过 MCP 工具执行 SQL 并查询验证（涉及 Flyway 迁移脚本时，确保与 `flyway_schema_history` 保持一致）。
   - **自动兜底（本地 Flyway / JDBC）**：若当前尚未挂载该目标库的 MCP Server（如本地 `baize_platform` PostgreSQL 暂未配置 MCP），则直接读取 `application-local.yml` 配置，通过 Flyway 迁移命令或 JDBC 将 SQL 真实执行到目标库并查询校验，同时向用户明确汇报执行结果与实查行数。
3. **验证与幂等要求**：
   - 所有建表与初始化 SQL 均应尽量保证幂等（`CREATE TABLE IF NOT EXISTS`、`ON CONFLICT DO NOTHING`）；
   - 执行后必须实查确认（表已存在、行数正确、Flyway 历史记录正常），再向用户汇报完成。
