-- ============================================================================
-- 「白泽」平台 Flyway V7：行业域字典配置表（sys_industry_domain）
-- 支撑系统管理页「行业域管理」Tab 与元本体/沙盘/萃取工作台动态读取行业域
-- ============================================================================

CREATE TABLE IF NOT EXISTS sys_industry_domain (
    id          BIGSERIAL PRIMARY KEY,
    domain_code VARCHAR(64)  NOT NULL UNIQUE,
    domain_name VARCHAR(128) NOT NULL,
    description TEXT         NOT NULL DEFAULT '',
    sort_order  INTEGER      NOT NULL DEFAULT 10,
    is_system   BOOLEAN      NOT NULL DEFAULT FALSE,
    status      VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',   -- ACTIVE / DISABLED
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_sys_industry_domain_status ON sys_industry_domain (status);

COMMENT ON TABLE sys_industry_domain IS '集团业务行业域配置表（驱动元本体、沙盘策略与萃取工作台动态分类）';

INSERT INTO sys_industry_domain (domain_code, domain_name, description, sort_order, is_system, status)
VALUES
    ('GENERAL', '全集团通用', '跨行业通用基础元本体、OA 审批与公共工单域', 1,  TRUE,  'ACTIVE'),
    ('TRANSIT', '公交运营',   '城市公交干线调度、新能源车场站与机务维保域', 10, TRUE,  'ACTIVE'),
    ('WATER',   '水务泵站',   '供水加压泵站、管网压力监测与应急抢修域',     20, TRUE,  'ACTIVE'),
    ('PARK',    '园区维保',   '产业园区设施巡检、能源运维与物业保障域',     30, FALSE, 'ACTIVE')
ON CONFLICT (domain_code) DO NOTHING;
