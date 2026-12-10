-- ============================================================================
-- 「白泽」平台 Flyway V6：独立组织部门树、角色权限模板、用户账号与登录认证体系
-- 兼容现有 V1-V5 表结构，零破坏平滑演进为 RBAC + ABAC 双轨底座
-- ============================================================================

-- 1. 树形部门与场站组织架构表（集团 → 二级单位 → 场站/部门 → 班组）
CREATE TABLE IF NOT EXISTS sys_department (
    id              BIGSERIAL PRIMARY KEY,
    dept_code       VARCHAR(64)  NOT NULL UNIQUE,
    dept_name       VARCHAR(128) NOT NULL,
    parent_code     VARCHAR(64),
    dept_type       VARCHAR(32)  NOT NULL DEFAULT 'DEPOT',   -- GROUP / COMPANY / DEPOT / TEAM
    ancestors       VARCHAR(512) NOT NULL DEFAULT '',        -- 祖先节点编码路径（逗号分隔）
    leader_name     VARCHAR(64)  NOT NULL DEFAULT '',
    sort_order      INTEGER      NOT NULL DEFAULT 10,
    status          VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',  -- ACTIVE / DISABLED
    description     TEXT         NOT NULL DEFAULT '',
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_sys_dept_parent ON sys_department (parent_code);
CREATE INDEX IF NOT EXISTS idx_sys_dept_status ON sys_department (status);

COMMENT ON TABLE sys_department IS '树形部门与场站组织架构表（与行级 ABAC depot_id 隔离体系直接统一）';

-- 初始化集团 → 二级单位 → 场站/中心三级标准组织树
INSERT INTO sys_department (dept_code, dept_name, parent_code, dept_type, ancestors, leader_name, sort_order, status, description)
VALUES
    ('GRP_ROOT',         '市交通与公用事业国有集团', NULL,             'GROUP',   '',                      '集团党委/总经理室', 1,  'ACTIVE', '集团顶层根节点'),
    ('COMP_BUS_1',       '公交运营一公司',           'GRP_ROOT',       'COMPANY', 'GRP_ROOT',              '运营一公司经理',   10, 'ACTIVE', '负责主城区公交干线与新能源场站运营'),
    ('COMP_WATER',       '城市水务运营公司',         'GRP_ROOT',       'COMPANY', 'GRP_ROOT',              '水务运营总监',     20, 'ACTIVE', '负责城市供水加压泵站与管网调度'),
    ('COMP_GROUP_OPS',   '集团运营监管部',           'GRP_ROOT',       'COMPANY', 'GRP_ROOT',              '王主管',           30, 'ACTIVE', '负责全集团运营合规督办与审计复盘'),
    ('COMP_GROUP_IT',    '集团数智化建设部',         'GRP_ROOT',       'COMPANY', 'GRP_ROOT',              '赵工',             40, 'ACTIVE', '负责白泽平台本体编排、萃取与权限治理'),
    ('DEPOT_WEST',       '公交城西场站',             'COMP_BUS_1',     'DEPOT',   'GRP_ROOT,COMP_BUS_1',   '张调度',           11, 'ACTIVE', '城西新能源公交枢纽与维保场站'),
    ('DEPOT_EAST',       '公交城东场站',             'COMP_BUS_1',     'DEPOT',   'GRP_ROOT,COMP_BUS_1',   '陈调度',           12, 'ACTIVE', '城东片区公交运营场站'),
    ('STATION_WATER_N1', '水务北一泵站',             'COMP_WATER',     'DEPOT',   'GRP_ROOT,COMP_WATER',   '刘站长',           21, 'ACTIVE', '北区供水加压主泵站'),
    ('GROUP_HQ',         '集团总部监管中心',         'COMP_GROUP_OPS', 'DEPOT',   'GRP_ROOT,COMP_GROUP_OPS','王主管',          31, 'ACTIVE', '集团级跨场站只读督办中心'),
    ('GROUP_IT',         '集团数智化中心',           'COMP_GROUP_IT',  'DEPOT',   'GRP_ROOT,COMP_GROUP_IT', '赵工',            41, 'ACTIVE', '平台级数智配置与安全治理中心')
ON CONFLICT (dept_code) DO NOTHING;

-- 2. 角色与四维默认权限模板表（RBAC）
CREATE TABLE IF NOT EXISTS sys_role (
    id                      BIGSERIAL PRIMARY KEY,
    role_code               VARCHAR(64)  NOT NULL UNIQUE,
    role_name               VARCHAR(64)  NOT NULL,
    role_category           VARCHAR(32)  NOT NULL DEFAULT 'CUSTOM',  -- FRONTLINE / SUPERVISOR / ADMIN / CUSTOM
    description             TEXT         NOT NULL DEFAULT '',
    is_system               BOOLEAN      NOT NULL DEFAULT FALSE,     -- 内置系统角色防删
    status                  VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',  -- ACTIVE / DISABLED
    default_menus           JSONB        NOT NULL DEFAULT '[]'::jsonb,
    default_datasources     JSONB        NOT NULL DEFAULT '[]'::jsonb,
    default_row_scope_mode  VARCHAR(32)  NOT NULL DEFAULT 'DEPOT',   -- DEPOT / OWNER_ONLY / GROUP_READONLY / ALL
    default_kb_ids          JSONB        NOT NULL DEFAULT '[]'::jsonb,
    default_actions         JSONB        NOT NULL DEFAULT '[]'::jsonb,
    sod_readonly            BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at              TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

COMMENT ON TABLE sys_role IS '角色定义与默认四维权限模板表（驱动菜单、数据源、ABAC默认模式、KB-ACL、Action与SoD）';

-- 初始化 4 个内置系统角色（完全对齐现有演示权限矩阵，管理员默认拥有独立 iam 菜单）
INSERT INTO sys_role (
    role_code, role_name, role_category, description, is_system, status,
    default_menus, default_datasources, default_row_scope_mode, default_kb_ids, default_actions, sod_readonly
)
VALUES
    (
        'DEPOT_DISPATCHER', '场站调度员', 'FRONTLINE',
        '负责本场站/本部门异常事件研判、备车调度、应急派单与拍照轻托管建单',
        TRUE, 'ACTIVE',
        '["workspace", "events", "knowledge"]'::jsonb,
        '["DS_HOSTED_BUS", "DS_MOCK_OA", "DS_MOCK_DISPATCH"]'::jsonb,
        'DEPOT',
        '["KB_BUS_SAFE", "KB_OA_HR", "KB_WATER_OPS"]'::jsonb,
        '["ACTION_DISPATCH_WORKORDER", "ACTION_OA_LEAVE", "ACTION_PHOTO_LEDGER"]'::jsonb,
        FALSE
    ),
    (
        'FIELD_MECHANIC', '一线维修员', 'FRONTLINE',
        '仅查看分派给本人的维修工单，支持回填处置进度与沉淀老师傅实战经验卡',
        TRUE, 'ACTIVE',
        '["workspace", "events", "knowledge"]'::jsonb,
        '["DS_HOSTED_BUS", "DS_MOCK_OA"]'::jsonb,
        'OWNER_ONLY',
        '["KB_MAINT_SOP", "KB_OA_HR"]'::jsonb,
        '["ACTION_REPAIR_FEEDBACK", "ACTION_EXP_SAVE", "ACTION_OA_LEAVE"]'::jsonb,
        FALSE
    ),
    (
        'GROUP_SUPERVISOR', '集团运营监管', 'SUPERVISOR',
        '跨场站全域只读监管与审计复盘角色，受 SoD 职责分离约束严禁越级修改一线工单',
        TRUE, 'ACTIVE',
        '["workspace", "events", "knowledge", "audit"]'::jsonb,
        '["DS_HOSTED_BUS", "DS_MOCK_OA", "DS_MOCK_DISPATCH", "DS_WATER_SCADA"]'::jsonb,
        'GROUP_READONLY',
        '["KB_BUS_SAFE", "KB_OA_HR", "KB_MAINT_SOP", "KB_WATER_OPS", "KB_FIN_SECRET"]'::jsonb,
        '["ACTION_GROUP_SUPERVISE", "ACTION_AUDIT_REPLAY"]'::jsonb,
        TRUE
    ),
    (
        'CONFIG_ADMIN', '数智配置管理员', 'ADMIN',
        '平台全域管理员，负责组织部门/角色/用户管理、本体编排、萃取发布与过程改进治理',
        TRUE, 'ACTIVE',
        '["workspace", "events", "knowledge", "audit", "extraction", "ontology", "iam", "governance"]'::jsonb,
        '["ALL"]'::jsonb,
        'ALL',
        '["ALL"]'::jsonb,
        '["ALL"]'::jsonb,
        FALSE
    )
ON CONFLICT (role_code) DO NOTHING;

-- 3. 扩展 sys_user_org：补齐登录账号、BCrypt 密码、部门编码、安全锁定与演示标记
ALTER TABLE sys_user_org ADD COLUMN IF NOT EXISTS username VARCHAR(64);
ALTER TABLE sys_user_org ADD COLUMN IF NOT EXISTS password_hash VARCHAR(255);
ALTER TABLE sys_user_org ADD COLUMN IF NOT EXISTS dept_code VARCHAR(64);
ALTER TABLE sys_user_org ADD COLUMN IF NOT EXISTS phone VARCHAR(32) NOT NULL DEFAULT '';
ALTER TABLE sys_user_org ADD COLUMN IF NOT EXISTS email VARCHAR(128) NOT NULL DEFAULT '';
ALTER TABLE sys_user_org ADD COLUMN IF NOT EXISTS must_change_password BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE sys_user_org ADD COLUMN IF NOT EXISTS last_login_at TIMESTAMPTZ;
ALTER TABLE sys_user_org ADD COLUMN IF NOT EXISTS login_fail_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE sys_user_org ADD COLUMN IF NOT EXISTS locked_until TIMESTAMPTZ;
ALTER TABLE sys_user_org ADD COLUMN IF NOT EXISTS is_demo_preset BOOLEAN NOT NULL DEFAULT FALSE;

-- 为内置 4 个演示账号初始化登录名、默认密码（Baize@2026 的 BCrypt 密文）与部门关联
UPDATE sys_user_org
SET username = 'zhang',
    password_hash = COALESCE(password_hash, '$2a$10$ZKH5JxaiVFPMjkgiZEPAxOGyyOAFbugXZCiSBjmIMzuxVxpB/1z56'),
    dept_code = COALESCE(dept_code, depot_id),
    phone = CASE WHEN phone = '' THEN '13800138001' ELSE phone END,
    is_demo_preset = TRUE
WHERE user_code = 'EMP_ZHANG';

UPDATE sys_user_org
SET username = 'li',
    password_hash = COALESCE(password_hash, '$2a$10$ZKH5JxaiVFPMjkgiZEPAxOGyyOAFbugXZCiSBjmIMzuxVxpB/1z56'),
    dept_code = COALESCE(dept_code, depot_id),
    phone = CASE WHEN phone = '' THEN '13800138002' ELSE phone END,
    is_demo_preset = TRUE
WHERE user_code = 'EMP_LI';

UPDATE sys_user_org
SET username = 'wang',
    password_hash = COALESCE(password_hash, '$2a$10$ZKH5JxaiVFPMjkgiZEPAxOGyyOAFbugXZCiSBjmIMzuxVxpB/1z56'),
    dept_code = COALESCE(dept_code, depot_id),
    phone = CASE WHEN phone = '' THEN '13800138003' ELSE phone END,
    is_demo_preset = TRUE
WHERE user_code = 'EMP_WANG';

UPDATE sys_user_org
SET username = 'admin',
    password_hash = COALESCE(password_hash, '$2a$10$ZKH5JxaiVFPMjkgiZEPAxOGyyOAFbugXZCiSBjmIMzuxVxpB/1z56'),
    dept_code = COALESCE(dept_code, depot_id),
    phone = CASE WHEN phone = '' THEN '13800138000' ELSE phone END,
    is_demo_preset = TRUE
WHERE user_code = 'EMP_ZHAO';

-- 兜底补齐其他可能已存在的用户记录
UPDATE sys_user_org
SET username = LOWER(user_code)
WHERE username IS NULL OR username = '';

UPDATE sys_user_org
SET password_hash = '$2a$10$ZKH5JxaiVFPMjkgiZEPAxOGyyOAFbugXZCiSBjmIMzuxVxpB/1z56'
WHERE password_hash IS NULL OR password_hash = '';

UPDATE sys_user_org
SET dept_code = depot_id
WHERE dept_code IS NULL OR dept_code = '';

CREATE UNIQUE INDEX IF NOT EXISTS idx_sys_user_org_username_uniq ON sys_user_org (LOWER(username));
CREATE INDEX IF NOT EXISTS idx_sys_user_org_dept_code ON sys_user_org (dept_code);

-- 4. 用户-角色多对多关联表（支持单角色与兼岗多角色）
CREATE TABLE IF NOT EXISTS sys_user_role (
    id          BIGSERIAL PRIMARY KEY,
    user_code   VARCHAR(64) NOT NULL REFERENCES sys_user_org(user_code) ON DELETE CASCADE,
    role_code   VARCHAR(64) NOT NULL REFERENCES sys_role(role_code) ON DELETE RESTRICT,
    is_primary  BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (user_code, role_code)
);

CREATE INDEX IF NOT EXISTS idx_sys_user_role_role ON sys_user_role (role_code);

COMMENT ON TABLE sys_user_role IS '用户与角色多对多绑定表（支持一岗多责/兼岗多角色）';

-- 自动为现有用户回填主角色绑定
INSERT INTO sys_user_role (user_code, role_code, is_primary)
SELECT u.user_code, u.role_code, TRUE
FROM sys_user_org u
JOIN sys_role r ON r.role_code = u.role_code
ON CONFLICT (user_code, role_code) DO NOTHING;

-- 5. 增强 sys_perm_policy：增加角色策略继承开关，并为管理员补齐独立 iam 菜单
ALTER TABLE sys_perm_policy
    ADD COLUMN IF NOT EXISTS inherit_role_policy BOOLEAN NOT NULL DEFAULT TRUE;

COMMENT ON COLUMN sys_perm_policy.inherit_role_policy IS '是否继承所绑定角色的默认四维权限模板（TRUE=角色并集+用户ABAC场站域，FALSE=完全使用用户级特例）';

UPDATE sys_perm_policy
SET allowed_menus = '["workspace", "events", "knowledge", "audit", "extraction", "ontology", "iam", "governance"]'::jsonb,
    updated_at = NOW()
WHERE user_code = 'EMP_ZHAO'
  AND NOT (allowed_menus @> '["iam"]'::jsonb);
