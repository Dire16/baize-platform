-- ============================================================================
-- 「白泽」平台 Flyway V1 初始化脚本：12 张核心表 DDL
-- 兼容标准 PostgreSQL 14-17 及 pgvector 扩展（若本地未安装 pgvector 自动降级 JSONB）
-- ============================================================================

-- 0. 尝试按需启用 pgvector 扩展（不阻塞无 pgvector 的本地 PostgreSQL 启动）
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_available_extensions WHERE name = 'vector') THEN
        CREATE EXTENSION IF NOT EXISTS vector;
        RAISE NOTICE '[Baize] pgvector extension enabled.';
    ELSE
        RAISE NOTICE '[Baize] pgvector extension not installed locally; kb_document_chunk will use embedding_json fallback.';
    END IF;
END
$$;

-- ============================================================================
-- 域一：组织与四维权限（2 张表）
-- ============================================================================

-- 1. 集团/单位/场站/岗位与员工基础信息
CREATE TABLE IF NOT EXISTS sys_user_org (
    id              BIGSERIAL PRIMARY KEY,
    user_code       VARCHAR(64)  NOT NULL UNIQUE,
    display_name    VARCHAR(64)  NOT NULL,
    role_code       VARCHAR(64)  NOT NULL,       -- DEPOT_DISPATCHER / FIELD_MECHANIC / GROUP_SUPERVISOR / CONFIG_ADMIN
    role_name       VARCHAR(64)  NOT NULL,
    group_name      VARCHAR(128) NOT NULL,       -- 集团名称
    company_name    VARCHAR(128) NOT NULL,       -- 二级所属单位
    depot_id        VARCHAR(64)  NOT NULL,       -- 所属场站/部门编码
    depot_name      VARCHAR(128) NOT NULL,       -- 所属场站/部门名称
    job_title       VARCHAR(64)  NOT NULL,       -- 岗位称呼
    avatar_badge    VARCHAR(32)  DEFAULT 'BZ',
    status          VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

COMMENT ON TABLE sys_user_org IS '组织与员工基础信息表（集团→单位→场站→岗位）';

-- 2. 四维权限策略表（场站 ABAC、知识库 KB-ACL、Action 权、临时授权有效期）
CREATE TABLE IF NOT EXISTS sys_perm_policy (
    id                  BIGSERIAL PRIMARY KEY,
    user_code           VARCHAR(64)  NOT NULL UNIQUE REFERENCES sys_user_org(user_code) ON DELETE CASCADE,
    allowed_menus       JSONB        NOT NULL DEFAULT '[]'::jsonb,  -- 可见前端菜单路由编码
    allowed_datasources JSONB        NOT NULL DEFAULT '[]'::jsonb,  -- ① 允许访问的数据源编码
    allowed_depot_ids   JSONB        NOT NULL DEFAULT '[]'::jsonb,  -- ② 行级 ABAC 场站范围（含 ALL）
    row_scope_mode      VARCHAR(32)  NOT NULL DEFAULT 'DEPOT',      -- DEPOT / OWNER_ONLY / GROUP_READONLY / ALL
    allowed_kb_ids      JSONB        NOT NULL DEFAULT '[]'::jsonb,  -- ③ 知识库 KB-ACL 授权清单
    allowed_actions     JSONB        NOT NULL DEFAULT '[]'::jsonb,  -- ④ Action 写回操作权清单
    sod_readonly        BOOLEAN      NOT NULL DEFAULT FALSE,        -- SoD 职责分离：集团监管禁止修改一线单
    temp_grants         JSONB        NOT NULL DEFAULT '[]'::jsonb,  -- 临时跨区支援授权（含过期时间）
    updated_by          VARCHAR(64)  DEFAULT 'SYSTEM',
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

COMMENT ON TABLE sys_perm_policy IS '四维动态权限策略表（数据源/ABAC场站域/知识库KB-ACL/Action与SoD）';

-- ============================================================================
-- 域二：白泽图与双模底座（3 张表）
-- ============================================================================

-- 3. 本体元模型定义（字段 Schema、数据源模式：托管 vs 外部连接器）
CREATE TABLE IF NOT EXISTS onto_object_type (
    id                  BIGSERIAL PRIMARY KEY,
    type_code           VARCHAR(64)  NOT NULL UNIQUE,   -- Asset / Incident / WorkOrder / Site / Plan
    type_name           VARCHAR(128) NOT NULL,
    industry_domain     VARCHAR(64)  NOT NULL DEFAULT 'GENERAL', -- TRANSIT / WATER / GENERAL
    adapter_mode        VARCHAR(32)  NOT NULL DEFAULT 'HOSTED_LEDGER', -- HOSTED_LEDGER / MOCK_LEGACY / HTTP_REST
    adapter_config      JSONB        NOT NULL DEFAULT '{}'::jsonb,
    field_schema        JSONB        NOT NULL DEFAULT '[]'::jsonb,     -- 动态字段元定义
    role_view_config    JSONB        NOT NULL DEFAULT '{}'::jsonb,     -- 三层视图投影：按角色裁剪字段与绑定按钮
    status              VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

COMMENT ON TABLE onto_object_type IS '白泽图本体元模型定义（支持内置轻托管与外部系统连接器双模切换）';

-- 4. 轻托管本体实例数据（JSONB 动态业务字段 + depot_id/owner_id 权限列）
CREATE TABLE IF NOT EXISTS onto_object_instance (
    id                  BIGSERIAL PRIMARY KEY,
    instance_code       VARCHAR(64)  NOT NULL UNIQUE,
    object_type_code    VARCHAR(64)  NOT NULL REFERENCES onto_object_type(type_code),
    industry_domain     VARCHAR(64)  NOT NULL DEFAULT 'TRANSIT',
    title               VARCHAR(256) NOT NULL,
    status              VARCHAR(32)  NOT NULL DEFAULT 'OPEN',
    severity            VARCHAR(16)  NOT NULL DEFAULT 'MEDIUM',  -- LOW / MEDIUM / HIGH / CRITICAL
    depot_id            VARCHAR(64)  NOT NULL,                   -- ABAC 行级权限隔离列
    depot_name          VARCHAR(128) NOT NULL,
    owner_id            VARCHAR(64),                             -- 责任人/分派维修员 user_code
    source_mode         VARCHAR(32)  NOT NULL DEFAULT 'HOSTED_LEDGER', -- HOSTED_LEDGER / MOCK_LEGACY
    external_ref_no     VARCHAR(64),                             -- 外部系统单号（如 OA-2026-8841）
    properties          JSONB        NOT NULL DEFAULT '{}'::jsonb,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_onto_inst_type_depot ON onto_object_instance (object_type_code, depot_id);
CREATE INDEX IF NOT EXISTS idx_onto_inst_owner ON onto_object_instance (owner_id);
CREATE INDEX IF NOT EXISTS idx_onto_inst_props_gin ON onto_object_instance USING GIN (properties);

COMMENT ON TABLE onto_object_instance IS '白泽图本体实例表（JSONB 动态属性 + 行级 ABAC 权限列）';

-- 5. 本体关联边（Link）与「老师傅实战经验卡」
CREATE TABLE IF NOT EXISTS onto_link_experience (
    id                  BIGSERIAL PRIMARY KEY,
    link_code           VARCHAR(64)  NOT NULL UNIQUE,
    link_type           VARCHAR(32)  NOT NULL,          -- RELATION / MASTER_EXPERIENCE
    source_instance_code VARCHAR(64) NOT NULL,
    target_instance_code VARCHAR(64),
    relation_label      VARCHAR(128) NOT NULL,
    experience_title    VARCHAR(256),
    experience_content  TEXT,
    contributor_code    VARCHAR(64),                    -- 署名贡献老师傅
    contributor_name    VARCHAR(64),
    reuse_count         INTEGER      NOT NULL DEFAULT 0,
    saved_minutes       INTEGER      NOT NULL DEFAULT 0,
    metadata            JSONB        NOT NULL DEFAULT '{}'::jsonb,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_onto_link_source ON onto_link_experience (source_instance_code);

COMMENT ON TABLE onto_link_experience IS '白泽图本体关联边与老师傅实战经验卡（含署名与复用统计）';

-- ============================================================================
-- 域三：知识库与规则沙盘（3 张表）
-- ============================================================================

-- 6. 业务分类知识库文档与切片（含 kb_id + 适用场景 + 向量列）
CREATE TABLE IF NOT EXISTS kb_document_chunk (
    id                  BIGSERIAL PRIMARY KEY,
    chunk_code          VARCHAR(64)  NOT NULL UNIQUE,
    kb_id               VARCHAR(64)  NOT NULL,          -- KB_BUS_SAFE / KB_OA_HR / KB_MAINT_SOP / KB_WATER_OPS / KB_FIN_SECRET
    kb_name             VARCHAR(128) NOT NULL,
    doc_type            VARCHAR(16)  NOT NULL DEFAULT 'SOP', -- SOP(📘参考手册) / RULES(⚖️强制规章)
    scene_description   TEXT         NOT NULL,          -- 适用场景描述（用于智能体自主路由）
    doc_title           VARCHAR(256) NOT NULL,
    doc_ref_no          VARCHAR(128),                   -- 红头文件文号
    content             TEXT         NOT NULL,
    embedding_json      JSONB,                          -- 无 pgvector 时的兼容向量存储
    security_level      VARCHAR(32)  NOT NULL DEFAULT 'INTERNAL', -- INTERNAL / CONFIDENTIAL
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_kb_chunk_kb_id ON kb_document_chunk (kb_id);

-- 若本地已安装 pgvector，则自动追加 vector(1024) 列
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_extension WHERE extname = 'vector') THEN
        ALTER TABLE kb_document_chunk ADD COLUMN IF NOT EXISTS embedding vector(1024);
    END IF;
END
$$;

COMMENT ON TABLE kb_document_chunk IS '业务分类知识库文档与切片表（支持 KB-ACL 硬隔离与 pgvector 向量检索）';

-- 7. 编译后的强制 ⚖️ RULES（红头文件原文 + SpEL 表达式 + 绑定 Action）
CREATE TABLE IF NOT EXISTS rule_definition (
    id                  BIGSERIAL PRIMARY KEY,
    rule_code           VARCHAR(64)  NOT NULL UNIQUE,   -- 如 RULE-SAFE-01 / RULE-OA-03
    rule_name           VARCHAR(128) NOT NULL,
    kb_id               VARCHAR(64)  NOT NULL,
    doc_ref_no          VARCHAR(128) NOT NULL,          -- 原文出处与文号
    original_text       TEXT         NOT NULL,          -- 红头文件原文条款
    spel_expression     TEXT         NOT NULL,          -- 编译后的 Java SpEL 表达式
    enforcement_level   VARCHAR(32)  NOT NULL DEFAULT 'HARD_BLOCK', -- HARD_BLOCK / WARN_CONFIRM
    bound_action_code   VARCHAR(64),                    -- 绑定的 Action 编码
    violation_message   VARCHAR(512) NOT NULL,
    status              VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

COMMENT ON TABLE rule_definition IS '编译后的强制规章 RULES（双态存储：红头文件原文 + Java SpEL 表达式）';

-- 8. 零代码 What-If 双方案沙盘 JSON 配置表
CREATE TABLE IF NOT EXISTS simulation_strategy (
    id                  BIGSERIAL PRIMARY KEY,
    sim_code            VARCHAR(64)  NOT NULL UNIQUE,   -- 如 SIM_BUS_BREAKDOWN / SIM_WATER_PUMP
    sim_name            VARCHAR(128) NOT NULL,
    industry_domain     VARCHAR(64)  NOT NULL,
    trigger_object_type VARCHAR(64)  NOT NULL,
    strategy_config     JSONB        NOT NULL,          -- 完整双方案资源查询、SpEL 指标、规则与预填映射 JSON
    version             INTEGER      NOT NULL DEFAULT 1,
    status              VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

COMMENT ON TABLE simulation_strategy IS '零代码 What-If 双方案沙盘策略配置表（1 个通用引擎驱动全行业）';

-- ============================================================================
-- 域四：动态动作与待办（2 张表）
-- ============================================================================

-- 9. Action 定义（JSON Schema 动态表单 + 目标适配器路由 + 绿通/并联规则）
CREATE TABLE IF NOT EXISTS action_definition (
    id                  BIGSERIAL PRIMARY KEY,
    action_code         VARCHAR(64)  NOT NULL UNIQUE,   -- ACTION_DISPATCH_WORKORDER / ACTION_OA_LEAVE 等
    action_name         VARCHAR(128) NOT NULL,
    target_object_type  VARCHAR(64)  NOT NULL,
    adapter_mode        VARCHAR(32)  NOT NULL DEFAULT 'HOSTED_LEDGER', -- HOSTED_LEDGER / MOCK_LEGACY / HTTP_REST
    form_schema         JSONB        NOT NULL DEFAULT '{}'::jsonb,     -- 动态表单 JSON Schema
    bound_rule_codes    JSONB        NOT NULL DEFAULT '[]'::jsonb,     -- 提交前强校验的 RULES 列表
    process_rule_config JSONB        NOT NULL DEFAULT '{}'::jsonb,     -- L3 过程优化配置（绿通/并联/AB角）
    sod_forbidden_roles JSONB        NOT NULL DEFAULT '["GROUP_SUPERVISOR"]'::jsonb, -- SoD 禁止角色
    status              VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

COMMENT ON TABLE action_definition IS '动态动作定义表（JSON Schema 表单 + 适配器路由 + 绿通并联过程配置）';

-- 10. 跨班次交接待办（自动挂起未确认恢复时间等事项）
CREATE TABLE IF NOT EXISTS handover_todo (
    id                      BIGSERIAL PRIMARY KEY,
    todo_code               VARCHAR(64)  NOT NULL UNIQUE,
    related_instance_code   VARCHAR(64)  NOT NULL,
    depot_id                VARCHAR(64)  NOT NULL,
    title                   VARCHAR(256) NOT NULL,
    missing_field_name      VARCHAR(128) NOT NULL,
    assignee_code           VARCHAR(64)  NOT NULL,
    shift_name              VARCHAR(64)  NOT NULL DEFAULT '晚班交接',
    status                  VARCHAR(32)  NOT NULL DEFAULT 'PENDING', -- PENDING / RESOLVED
    created_at              TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    resolved_at             TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_handover_depot_status ON handover_todo (depot_id, status);

COMMENT ON TABLE handover_todo IS '跨班次交接待办表（自动挂起未确认恢复时间等关键待核实项）';

-- ============================================================================
-- 域五：萃取与审计优化（2 张表）
-- ============================================================================

-- 11. 萃取工作台 4 合 1 草稿与版本发布记录
CREATE TABLE IF NOT EXISTS extraction_draft (
    id                  BIGSERIAL PRIMARY KEY,
    draft_code          VARCHAR(64)  NOT NULL UNIQUE,
    draft_title         VARCHAR(256) NOT NULL,
    industry_domain     VARCHAR(64)  NOT NULL,
    source_materials    JSONB        NOT NULL DEFAULT '[]'::jsonb,  -- 录音/PDF/DDL/Excel 素材清单
    draft_payload       JSONB        NOT NULL DEFAULT '{}'::jsonb,  -- 4合1结构化草稿(本体/Rules/沙盘/权限经验)
    impact_scan_result  JSONB        NOT NULL DEFAULT '{}'::jsonb,  -- 新规影响面测算结果
    status              VARCHAR(32)  NOT NULL DEFAULT 'DRAFT',      -- DRAFT / REVIEWED / PUBLISHED
    created_by          VARCHAR(64)  NOT NULL,
    published_by        VARCHAR(64),
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    published_at        TIMESTAMPTZ
);

COMMENT ON TABLE extraction_draft IS '萃取工作台 4 合 1 草稿与版本发布记录表（仅配置管理员可见）';

-- 12. 全链路不可篡改审计账本（快照、引用 Rules、Diff、越权日志、全节点时间戳）
CREATE TABLE IF NOT EXISTS audit_event_log (
    id                  BIGSERIAL PRIMARY KEY,
    trace_id            VARCHAR(64)  NOT NULL,
    event_type          VARCHAR(32)  NOT NULL,          -- PERM_INTERCEPT / ACTION_EXEC / QUERY_TRACE / RULE_CHECK / CONFIG_PUBLISH
    decision_result     VARCHAR(32)  NOT NULL,          -- ALLOWED / DENIED / BLOCKED_BY_RULE
    deny_code           VARCHAR(64),                    -- PERM_DEPOT_DENIED / KB_BUSINESS_AUTH_DENIED / PERM_SOD_VIOLATION
    operator_code       VARCHAR(64)  NOT NULL,
    operator_name       VARCHAR(64)  NOT NULL,
    operator_role       VARCHAR(64)  NOT NULL,
    depot_id            VARCHAR(64),
    target_resource     VARCHAR(256) NOT NULL,
    detail_message      TEXT         NOT NULL,
    cited_rule_codes    JSONB        NOT NULL DEFAULT '[]'::jsonb,
    snapshot_payload    JSONB        NOT NULL DEFAULT '{}'::jsonb,
    diff_payload        JSONB        NOT NULL DEFAULT '{}'::jsonb, -- AI预填 vs 人工修改 Diff
    t1_alert_at         TIMESTAMPTZ,                               -- 耗时X光：发起/告警时间
    t2_accepted_at      TIMESTAMPTZ,                               -- 耗时X光：人工接单时间
    t3_submitted_at     TIMESTAMPTZ,                               -- 耗时X光：提交方案时间
    t4_approved_at      TIMESTAMPTZ,                               -- 耗时X光：审批通过时间
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_audit_event_type ON audit_event_log (event_type, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_audit_operator ON audit_event_log (operator_code, created_at DESC);

COMMENT ON TABLE audit_event_log IS '全链路不可篡改审计账本（越权拦截、规则引用、预填Diff与耗时X光时间戳）';
