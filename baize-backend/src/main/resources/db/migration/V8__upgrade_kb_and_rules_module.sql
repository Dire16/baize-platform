-- ============================================================================
-- 「白泽」平台 Flyway V8：知识库与规章制度模块升级 + 丰富业务知识库与规章初始化数据
-- 1. 新增 kb_space 知识库主表（支持空库创建、行业域分类、安全密级、归属部门、AI 路由场景配置）
-- 2. 扩展 kb_document_chunk 与 rule_definition 字段（来源文件、生效日期、状态、元本体绑定、版本）
-- 3. 补齐并初始化 8 大业务知识库、18 条真实国企规章/SOP 切片与 8 条可执行 SpEL 强制规章
-- 4. 同步默认角色 KB-ACL 授权（保持机密财务库对一线岗位严格隔离，便于验证 403 红牌拦截）
-- ============================================================================

-- 1. 业务分类知识库主表
CREATE TABLE IF NOT EXISTS kb_space (
    id                BIGSERIAL PRIMARY KEY,
    kb_id             VARCHAR(64)  NOT NULL UNIQUE,
    kb_name           VARCHAR(128) NOT NULL,
    industry_domain   VARCHAR(64)  NOT NULL DEFAULT 'GENERAL',
    doc_type          VARCHAR(16)  NOT NULL DEFAULT 'SOP',       -- SOP / RULES
    scene_description TEXT         NOT NULL DEFAULT '',
    security_level    VARCHAR(32)  NOT NULL DEFAULT 'INTERNAL',  -- PUBLIC / INTERNAL / CONFIDENTIAL
    owner_dept_code   VARCHAR(64)  NOT NULL DEFAULT 'GROUP_HQ',
    tags              JSONB        NOT NULL DEFAULT '[]'::jsonb,
    status            VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',    -- ACTIVE / ARCHIVED
    created_by        VARCHAR(64)  NOT NULL DEFAULT 'SYSTEM',
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_kb_space_domain_status ON kb_space (industry_domain, status);
CREATE INDEX IF NOT EXISTS idx_kb_space_doc_type ON kb_space (doc_type);

COMMENT ON TABLE kb_space IS '业务分类知识库目录主表（支撑 KB-ACL 角色授权、AI 场景自主路由与多行业域治理）';

-- 2. 扩展 kb_document_chunk 文档切片表
ALTER TABLE kb_document_chunk ADD COLUMN IF NOT EXISTS tags JSONB NOT NULL DEFAULT '[]'::jsonb;
ALTER TABLE kb_document_chunk ADD COLUMN IF NOT EXISTS source_file_name VARCHAR(256);
ALTER TABLE kb_document_chunk ADD COLUMN IF NOT EXISTS effective_date VARCHAR(32);
ALTER TABLE kb_document_chunk ADD COLUMN IF NOT EXISTS status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE kb_document_chunk ADD COLUMN IF NOT EXISTS updated_by VARCHAR(64) NOT NULL DEFAULT 'SYSTEM';
ALTER TABLE kb_document_chunk ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

CREATE INDEX IF NOT EXISTS idx_kb_chunk_status ON kb_document_chunk (kb_id, status);

-- 3. 扩展 rule_definition 强制规章表
ALTER TABLE rule_definition ADD COLUMN IF NOT EXISTS industry_domain VARCHAR(64) NOT NULL DEFAULT 'GENERAL';
ALTER TABLE rule_definition ADD COLUMN IF NOT EXISTS target_object_type VARCHAR(64);
ALTER TABLE rule_definition ADD COLUMN IF NOT EXISTS source_chunk_code VARCHAR(64);
ALTER TABLE rule_definition ADD COLUMN IF NOT EXISTS rule_version INTEGER NOT NULL DEFAULT 1;
ALTER TABLE rule_definition ADD COLUMN IF NOT EXISTS updated_by VARCHAR(64) NOT NULL DEFAULT 'SYSTEM';

CREATE INDEX IF NOT EXISTS idx_rule_def_kb_status ON rule_definition (kb_id, status);
CREATE INDEX IF NOT EXISTS idx_rule_def_action ON rule_definition (bound_action_code);

-- 4. 初始化 8 个核心业务知识库（既有 5 个回填 + 新增 3 个高价值国企场景知识库）
INSERT INTO kb_space (
    kb_id, kb_name, industry_domain, doc_type, scene_description,
    security_level, owner_dept_code, tags, status, created_by
)
VALUES
    (
        'KB_BUS_SAFE', '公交运营安全与调度库', 'TRANSIT', 'RULES',
        '适用场景：公交故障停运、备用车顶班、发车间隔调整、早晚高峰乘客转运及新能源电量红线校验',
        'INTERNAL', 'COMP_BUS_1',
        '["公交调度", "备用车SOC", "停运应急", "安全红线"]'::jsonb,
        'ACTIVE', 'SYSTEM'
    ),
    (
        'KB_OA_HR', '综合 OA 与人事考勤库', 'GENERAL', 'RULES',
        '适用场景：员工请假、年休假、调休、考勤补卡、一线排班冲突校验及严禁代请假规定',
        'INTERNAL', 'GROUP_HQ',
        '["OA请假", "班次交接", "考勤制度", "薪酬福利"]'::jsonb,
        'ACTIVE', 'SYSTEM'
    ),
    (
        'KB_MAINT_SOP', '机务维保技术手册库', 'TRANSIT', 'SOP',
        '适用场景：纯电动客车高压互锁排查、空调压缩机检修、绝缘阻值测试、气动车门及零部件更换标准',
        'INTERNAL', 'DEPOT_WEST',
        '["高压互锁", "HVIL", "空调检修", "绝缘测试", "机务SOP"]'::jsonb,
        'ACTIVE', 'SYSTEM'
    ),
    (
        'KB_WATER_OPS', '水务泵站保压与抢修库', 'WATER', 'RULES',
        '适用场景：加压泵站出口压力骤降、变频器过温、备用泵切换、管网爆管抢修与水质余氯保压红线',
        'INTERNAL', 'COMP_WATER',
        '["水压红线", "备泵切换", "管网抢修", "SCADA告警"]'::jsonb,
        'ACTIVE', 'SYSTEM'
    ),
    (
        'KB_FIN_SECRET', '财务与招采机密红线库', 'GENERAL', 'RULES',
        '适用场景：大额维保备件招采标底、集团资金调拨审批权限、关联交易与三重一大审计红线（仅集团监管与管理员可见）',
        'CONFIDENTIAL', 'COMP_GROUP_OPS',
        '["招采标底", "大额资金", "三重一大", "审计红线"]'::jsonb,
        'ACTIVE', 'SYSTEM'
    ),
    (
        'KB_ENERGY_CHARGE', '新能源场站充电与电池安全库', 'TRANSIT', 'RULES',
        '适用场景：新能源公交场站夜间集中充电、动力电池热失控预警、峰谷错峰充电、快充桩过载及消防处置规程',
        'INTERNAL', 'DEPOT_WEST',
        '["充电安全", "电池热失控", "充电桩过载", "夜间巡检"]'::jsonb,
        'ACTIVE', 'SYSTEM'
    ),
    (
        'KB_SAFETY_EMERG', '集团极端天气与应急响应库', 'GENERAL', 'RULES',
        '适用场景：暴雨台风防汛停运阈值、积水路段涉水红线、应急物资跨场站调拨及重大突发事件 15 分钟快报制度',
        'INTERNAL', 'GROUP_HQ',
        '["防汛防台", "涉水停运", "应急快报", "跨区支援"]'::jsonb,
        'ACTIVE', 'SYSTEM'
    ),
    (
        'KB_PARK_FACILITY', '园区设施巡检与能耗运维库', 'PARK', 'SOP',
        '适用场景：产业园区变配电室巡检、中央空调冷水机组节能运行、电梯特种设备年检及消防水泵房维保标准',
        'INTERNAL', 'GROUP_HQ',
        '["配电巡检", "暖通节能", "特种设备", "消防维保"]'::jsonb,
        'ACTIVE', 'SYSTEM'
    )
ON CONFLICT (kb_id) DO UPDATE SET
    industry_domain = EXCLUDED.industry_domain,
    tags = CASE WHEN kb_space.tags = '[]'::jsonb THEN EXCLUDED.tags ELSE kb_space.tags END,
    owner_dept_code = COALESCE(NULLIF(kb_space.owner_dept_code, ''), EXCLUDED.owner_dept_code);

-- 回填任何由萃取工作台动态创建、尚未进入 kb_space 的历史知识库
INSERT INTO kb_space (kb_id, kb_name, industry_domain, doc_type, scene_description, security_level)
SELECT DISTINCT ON (kb_id)
    kb_id, kb_name, 'GENERAL', doc_type, scene_description, security_level
FROM kb_document_chunk
WHERE kb_id NOT IN (SELECT kb_id FROM kb_space)
ON CONFLICT (kb_id) DO NOTHING;

-- 5. 补齐既有切片的元数据（标签、生效日期、来源文件）
UPDATE kb_document_chunk
SET tags = '["备用车SOC", "早晚高峰", "乘客转运"]'::jsonb,
    effective_date = COALESCE(effective_date, '2026-01-15'),
    source_file_name = COALESCE(source_file_name, '交集安字〔2026〕12号_新能源公交运营安全红线管理办法.pdf')
WHERE chunk_code = 'KB-BUS-001';

UPDATE kb_document_chunk
SET tags = '["一线请假", "排班冲突", "替班交接"]'::jsonb,
    effective_date = COALESCE(effective_date, '2026-02-01'),
    source_file_name = COALESCE(source_file_name, '交集人字〔2026〕03号_一线岗位请假与班次交接管理规定.pdf')
WHERE chunk_code = 'KB-OA-001';

UPDATE kb_document_chunk
SET tags = '["HVIL", "MSD开关", "绝缘阻值", "高压安全"]'::jsonb,
    effective_date = COALESCE(effective_date, '2025-09-01'),
    source_file_name = COALESCE(source_file_name, '机务技规〔2025〕08号_纯电动客车高压互锁排查规程.docx')
WHERE chunk_code = 'KB-MAINT-001';

UPDATE kb_document_chunk
SET tags = '["出口水压", "备泵切换", "变频器过温"]'::jsonb,
    effective_date = COALESCE(effective_date, '2026-03-01'),
    source_file_name = COALESCE(source_file_name, '水务运字〔2026〕07号_加压泵站应急保压调度规程.pdf')
WHERE chunk_code = 'KB-WATER-001';

UPDATE kb_document_chunk
SET tags = '["招采标底", "50万元门槛", "双人复核"]'::jsonb,
    effective_date = COALESCE(effective_date, '2026-01-01'),
    source_file_name = COALESCE(source_file_name, '交集财密〔2026〕01号_大额招采标底与资金监管保密制度.pdf')
WHERE chunk_code = 'KB-FIN-001';

-- 6. 新增丰富、真实的国企规章与 SOP 知识切片（共扩展至 18 条）
INSERT INTO kb_document_chunk (
    chunk_code, kb_id, kb_name, doc_type, scene_description,
    doc_title, doc_ref_no, content, security_level, tags, source_file_name, effective_date, status
)
VALUES
    -- 公交运营安全与调度库（补充 2 条）
    (
        'KB-BUS-002', 'KB_BUS_SAFE', '公交运营安全与调度库', 'RULES',
        '适用场景：公交故障停运、备用车顶班、发车间隔调整、早晚高峰乘客转运及新能源电量红线校验',
        '早晚高峰主干线故障停运 15 分钟快速转运与派单细则（第18条）', '交集安字〔2026〕12号',
        '主干线（K字头及快线）单车故障滞留乘客超过 30 人时，场站调度员须在接报后 5 分钟内完成双方案沙盘比选并下达顶班或区间加密指令；若预计维修耗时超过 45 分钟且未填写预计恢复时间，系统自动生成跨班次交接待办并抄送当班站长。',
        'INTERNAL', '["高峰主干线", "15分钟转运", "交接待办"]'::jsonb,
        '交集安字〔2026〕12号_新能源公交运营安全红线管理办法.pdf', '2026-01-15', 'ACTIVE'
    ),
    (
        'KB-BUS-003', 'KB_BUS_SAFE', '公交运营安全与调度库', 'RULES',
        '适用场景：公交故障停运、备用车顶班、发车间隔调整、早晚高峰乘客转运及新能源电量红线校验',
        '运营车辆带病出车与制动/转向一票否决条款（第24条）', '交集安字〔2026〕12号',
        '凡存在制动气压低于 0.65MPa、转向助力失效、动力电池绝缘阻值低于 500Ω/V 或气动车门安全联锁异常的运营车辆，一律执行“零容忍一票否决”强制停运，严禁任何调度员或车队队长签字放行带病出车。',
        'INTERNAL', '["一票否决", "制动气压", "绝缘阻值", "严禁带病出车"]'::jsonb,
        '交集安字〔2026〕12号_新能源公交运营安全红线管理办法.pdf', '2026-01-15', 'ACTIVE'
    ),
    -- 综合 OA 与人事考勤库（补充 2 条）
    (
        'KB-OA-002', 'KB_OA_HR', '综合 OA 与人事考勤库', 'RULES',
        '适用场景：员工请假、年休假、调休、考勤补卡、一线排班冲突校验及严禁代请假规定',
        '常规事假/年休假风险分级绿通审批指引（第9条）', '交集人字〔2026〕03号',
        '员工申请 2 天（含）以内年休假或调休，经系统自动核验无在岗排班冲突（或已落实同场站有资质替班交接人）的，纳入低风险绿通自动核准并同步抄送部门负责人，消除 16 小时以上排队积压；连续请假超过 3 天须由二级单位分管领导会签。',
        'INTERNAL', '["绿通审批", "年休假", "3天会签"]'::jsonb,
        '交集人字〔2026〕03号_一线岗位请假与班次交接管理规定.pdf', '2026-02-01', 'ACTIVE'
    ),
    (
        'KB-OA-003', 'KB_OA_HR', '综合 OA 与人事考勤库', 'SOP',
        '适用场景：员工请假、年休假、调休、考勤补卡、一线排班冲突校验及严禁代请假规定',
        '跨场站临时应急支援借调与权限自动回收操作指引', '交集人字〔2026〕11号',
        '因大客流保障或应急抢修需跨场站借调调度员或维修骨干的，由支援接收场站发起临时授权申请，明确支援起止时间（单次最长不超过 72 小时）；授权到期后白泽四维权限网关自动回收跨场站数据域与派单权，无需人工手动清理。',
        'INTERNAL', '["跨场站支援", "临时授权", "到期回收"]'::jsonb,
        '交集人字〔2026〕11号_跨场站临时借调指引.docx', '2026-03-10', 'ACTIVE'
    ),
    -- 机务维保技术手册库（补充 2 条）
    (
        'KB-MAINT-002', 'KB_MAINT_SOP', '机务维保技术手册库', 'SOP',
        '适用场景：纯电动客车高压互锁排查、空调压缩机检修、绝缘阻值测试、气动车门及零部件更换标准',
        '电动客车空调压缩机异响与制冷衰减阶梯排查手册', '机务技规〔2025〕14号',
        '1. 先检测低压 24V 供电及空调控制器故障码（如 HVAC-COMP-02）；2. 听诊压缩机涡旋盘轴承及减振橡胶垫老化情况；3. 校验高压变频驱动模块相间绝缘阻值（应 ≥ 50MΩ）；4. 实测高低压管路压力（高压 1.4~1.8MPa、低压 0.25~0.40MPa），禁止未回收制冷剂直接拆管。',
        'INTERNAL', '["HVAC-COMP-02", "空调压缩机", "制冷剂回收"]'::jsonb,
        '机务技规〔2025〕14号_电动客车空调检修手册.docx', '2025-11-01', 'ACTIVE'
    ),
    (
        'KB-MAINT-003', 'KB_MAINT_SOP', '机务维保技术手册库', 'SOP',
        '适用场景：纯电动客车高压互锁排查、空调压缩机检修、绝缘阻值测试、气动车门及零部件更换标准',
        '气动内摆门关闭延迟与安全联锁阀校验作业指导书', '机务技规〔2026〕02号',
        '当车门关闭时间超过 3.5 秒或触发 DOOR-PNEU-07 安全联锁告警时：依次检查储气筒工作气压（标准 0.70~0.80MPa）、电磁换向阀消音器是否积油堵塞、门泵缓冲节流螺钉开度及防夹胶条气囊灵敏度；修复后须连续开关门测试 20 次无异常方可签字放行。',
        'INTERNAL', '["DOOR-PNEU-07", "气动车门", "防夹测试"]'::jsonb,
        '机务技规〔2026〕02号_气动车门维保SOP.pdf', '2026-01-20', 'ACTIVE'
    ),
    -- 水务泵站保压与抢修库（补充 1 条）
    (
        'KB-WATER-002', 'KB_WATER_OPS', '水务泵站保压与抢修库', 'RULES',
        '适用场景：加压泵站出口压力骤降、变频器过温、备用泵切换、管网爆管抢修与水质余氯保压红线',
        '供水管网二次加压余氯与浊度安全保障条款（第11条）', '水务运字〔2026〕07号',
        '泵站切换备用机组或管网抢修恢复通水前，必须完成管网末梢冲洗排放，确认出厂及末梢余氯保持在 0.05~0.80mg/L、浑浊度 ≤ 0.5NTU 后方可并网供水；受影响户数超过 500 户的减压调度须同步报备集团运营监管中心。',
        'INTERNAL', '["余氯标准", "浑浊度", "500户报备"]'::jsonb,
        '水务运字〔2026〕07号_加压泵站应急保压调度规程.pdf', '2026-03-01', 'ACTIVE'
    ),
    -- 财务与招采机密红线库（补充 1 条）
    (
        'KB-FIN-002', 'KB_FIN_SECRET', '财务与招采机密红线库', 'RULES',
        '适用场景：大额维保备件招采标底、集团资金调拨审批权限、关联交易与三重一大审计红线（仅集团监管与管理员可见）',
        '应急抢修单笔处置费用分级审批与事后审计红线（第6条）', '交集财密〔2026〕01号',
        '二级单位场站应急抢修单笔预估处置成本超过 50,000 元的，须经集团财务部与审计风控部联合线上复核并附三家比价依据；严禁通过拆单方式将大额维修工程化整为零规避招采审批，审计账本自动追踪同设备 30 日累计支出。',
        'CONFIDENTIAL', '["应急费用红线", "严禁拆单", "三家比价"]'::jsonb,
        '交集财密〔2026〕01号_大额招采标底与资金监管保密制度.pdf', '2026-01-01', 'ACTIVE'
    ),
    -- 新能源场站充电与电池安全库（3 条）
    (
        'KB-CHG-001', 'KB_ENERGY_CHARGE', '新能源场站充电与电池安全库', 'RULES',
        '适用场景：新能源公交场站夜间集中充电、动力电池热失控预警、峰谷错峰充电、快充桩过载及消防处置规程',
        '场站夜间充电动力电池温升红线与强制断电规程（第4条）', '交集能字〔2026〕05号',
        '夜间集中充电期间，BMS 监测单节电芯最高温度超过 55℃ 或温升速率连续 2 分钟超过 2℃/min、或单体压差大于 150mV 时，充电监控系统及场站值班员必须立即切断对应充电枪电源并隔离相邻 2 个车位，严禁继续补电。',
        'INTERNAL', '["电池温度55℃", "热失控断电", "车位隔离"]'::jsonb,
        '交集能字〔2026〕05号_新能源场站充电与电池安全规范.pdf', '2026-04-01', 'ACTIVE'
    ),
    (
        'KB-CHG-002', 'KB_ENERGY_CHARGE', '新能源场站充电与电池安全库', 'RULES',
        '适用场景：新能源公交场站夜间集中充电、动力电池热失控预警、峰谷错峰充电、快充桩过载及消防处置规程',
        '大功率直流快充桩配电负载率与峰谷电价错峰调度要求（第9条）', '交集能字〔2026〕05号',
        '场站箱式变压器实时负载率严禁超过 85%，超过 80% 时自动触发有序充电功率降额策略；日常运营车辆应在 23:00–07:00 低谷电价时段完成 SOC 95% 慢充均衡，日间峰段快充单次上限不超过 SOC 85% 以延缓电池衰减。',
        'INTERNAL', '["变压器负载85%", "峰谷错峰", "日间快充上限"]'::jsonb,
        '交集能字〔2026〕05号_新能源场站充电与电池安全规范.pdf', '2026-04-01', 'ACTIVE'
    ),
    (
        'KB-CHG-003', 'KB_ENERGY_CHARGE', '新能源场站充电与电池安全库', 'SOP',
        '适用场景：新能源公交场站夜间集中充电、动力电池热失控预警、峰谷错峰充电、快充桩过载及消防处置规程',
        '充电区初期冒烟与电池热失控消防应急处置步骤', '交集能字〔2026〕05号',
        '1. 立即拍下充电桩急停蘑菇按钮并切断配电室总馈线开关；2. 疏散半径 30 米内无关人员及周边可移动车辆；3. 使用场站配备的专用水基型/全氟己酮灭火装置持续对电池包泄压阀部位降温抑爆，严禁打开电池箱盖；4. 同步拨打 119 并向集团应急指挥中心上报。',
        'INTERNAL', '["急停断电", "30米疏散", "持续降温", "消防处置"]'::jsonb,
        '交集能字〔2026〕05号_新能源场站充电与电池安全规范.pdf', '2026-04-01', 'ACTIVE'
    ),
    -- 集团极端天气与应急响应库（2 条）
    (
        'KB-EMG-001', 'KB_SAFETY_EMERG', '集团极端天气与应急响应库', 'RULES',
        '适用场景：暴雨台风防汛停运阈值、积水路段涉水红线、应急物资跨场站调拨及重大突发事件 15 分钟快报制度',
        '暴雨积水纯电动公交涉水深度硬红线与强制停运条款（第5条）', '交集应字〔2026〕09号',
        '气象部门发布暴雨橙色/红色预警或路面静态积水深度超过 25cm（纯电动客车电池包下沿安全涉水线）时，途经该积水路段的运营线路必须立即采取绕行、缩线或停运措施，严禁冒险强行涉水通行。',
        'INTERNAL', '["积水25cm红线", "暴雨预警", "强制绕行停运"]'::jsonb,
        '交集应字〔2026〕09号_极端天气与突发事件应急响应办法.pdf', '2026-05-01', 'ACTIVE'
    ),
    (
        'KB-EMG-002', 'KB_SAFETY_EMERG', '集团极端天气与应急响应库', 'RULES',
        '适用场景：暴雨台风防汛停运阈值、积水路段涉水红线、应急物资跨场站调拨及重大突发事件 15 分钟快报制度',
        '重大突发运营事件 15 分钟快报与集团监管督办机制（第14条）', '交集应字〔2026〕09号',
        '凡发生 CRITICAL 级重大故障、滞留乘客超 100 人、供水受影响超 1000 户或涉及人员受伤的突发事件，事发场站须在 15 分钟内通过白泽平台提交首报并同步触发集团监管中心只读督办视图，严禁迟报、瞒报或私自删改原始工单。',
        'INTERNAL', '["15分钟快报", "CRITICAL级别", "严禁瞒报"]'::jsonb,
        '交集应字〔2026〕09号_极端天气与突发事件应急响应办法.pdf', '2026-05-01', 'ACTIVE'
    ),
    -- 园区设施巡检与能耗运维库（2 条）
    (
        'KB-PARK-001', 'KB_PARK_FACILITY', '园区设施巡检与能耗运维库', 'SOP',
        '适用场景：产业园区变配电室巡检、中央空调冷水机组节能运行、电梯特种设备年检及消防水泵房维保标准',
        '园区 10kV 变配电室日常红外测温与倒闸作业规范', '园维技字〔2026〕04号',
        '每日早晚负荷高峰各开展一次母排接头红外测温，接头温升超过 70℃ 或三相电流不平衡度超过 15% 须立即开具缺陷工单；高压倒闸操作严格执行“两票三制”（操作票、工作票；交接班制、巡回检查制、设备定期试验轮换制），须双人监护执行。',
        'INTERNAL', '["10kV配电", "红外测温", "两票三制"]'::jsonb,
        '园维技字〔2026〕04号_园区变配电与机电运维SOP.docx', '2026-03-15', 'ACTIVE'
    ),
    (
        'KB-PARK-002', 'KB_PARK_FACILITY', '园区设施巡检与能耗运维库', 'SOP',
        '适用场景：产业园区变配电室巡检、中央空调冷水机组节能运行、电梯特种设备年检及消防水泵房维保标准',
        '园区特种设备（电梯/压力容器）检验有效期预警与停用标准', '园维技字〔2026〕06号',
        '电梯与消防压力容器须在法定定期检验有效期届满前 30 天发起复检预约；任何超过检验有效期或安全钳/限速器联动试验不合格的特种设备必须立即挂牌停用，严禁超期服役运行。',
        'INTERNAL', '["特种设备", "30天复检预警", "严禁超期服役"]'::jsonb,
        '园维技字〔2026〕06号_园区特种设备安全维保规范.pdf', '2026-04-10', 'ACTIVE'
    )
ON CONFLICT (chunk_code) DO NOTHING;

-- 7. 回填既有 2 条规则元数据，并补充 6 条跨业务可执行 SpEL 强制规章（合计 8 条）
UPDATE rule_definition
SET industry_domain = 'TRANSIT',
    target_object_type = 'Incident',
    source_chunk_code = 'KB-BUS-001'
WHERE rule_code = 'RULE-SAFE-01';

UPDATE rule_definition
SET industry_domain = 'GENERAL',
    target_object_type = 'LeaveRequest',
    source_chunk_code = 'KB-OA-001'
WHERE rule_code = 'RULE-OA-03';

INSERT INTO rule_definition (
    rule_code, rule_name, kb_id, doc_ref_no, original_text, spel_expression,
    enforcement_level, bound_action_code, violation_message, status,
    industry_domain, target_object_type, source_chunk_code, rule_version, updated_by
)
VALUES
    (
        'RULE-WATER-07', '管网末梢水压跌破 0.28MPa 持续 3 分钟强制切备泵',
        'KB_WATER_OPS', '水务运字〔2026〕07号 第7条',
        '管网末梢压力跌破 0.28MPa 持续超过 3 分钟时，须优先启动健康度达标的备用机组切换，严禁带病超温运行主泵。',
        '#incident.pressureMpa != null && #incident.pressureMpa < 0.28 && (#incident.durationMin == null || #incident.durationMin >= 3)',
        'HARD_BLOCK', 'ACTION_DISPATCH_WORKORDER',
        '触发红线 [RULE-WATER-07]：管网末梢压力低于 0.28MPa 且持续达 3 分钟，必须优先执行备用机组切换保压！',
        'ACTIVE', 'WATER', 'Incident', 'KB-WATER-001', 1, 'SYSTEM'
    ),
    (
        'RULE-CHG-01', '动力电池充电温度超 55℃ 强制断电隔离',
        'KB_ENERGY_CHARGE', '交集能字〔2026〕05号 第4条',
        '夜间集中充电期间，BMS 监测单节电芯最高温度超过 55℃ 或单体压差大于 150mV 时，必须立即切断充电电源并隔离相邻车位，严禁继续充电。',
        '(#form.batteryMaxTemp != null && #form.batteryMaxTemp > 55) || (#form.cellVoltageDiffMv != null && #form.cellVoltageDiffMv > 150)',
        'HARD_BLOCK', 'ACTION_DISPATCH_WORKORDER',
        '触发红线 [RULE-CHG-01]：电池电芯温度超 55℃ 或压差超 150mV，存在热失控风险，严禁继续充电，请立即断电隔离！',
        'ACTIVE', 'TRANSIT', 'Asset', 'KB-CHG-001', 1, 'SYSTEM'
    ),
    (
        'RULE-EMG-05', '积水深度超 25cm 严禁纯电公交强行涉水',
        'KB_SAFETY_EMERG', '交集应字〔2026〕09号 第5条',
        '路面静态积水深度超过 25cm 时，纯电动公交线路必须采取绕行、缩线或停运措施，严禁冒险强行涉水通行。',
        '#form.waterDepthCm != null && #form.waterDepthCm > 25',
        'HARD_BLOCK', 'ACTION_DISPATCH_WORKORDER',
        '触发红线 [RULE-EMG-05]：路段积水深度超过 25cm 电池安全涉水红线，严禁派车通行，请改派绕行或停运指令！',
        'ACTIVE', 'GENERAL', 'Incident', 'KB-EMG-001', 1, 'SYSTEM'
    ),
    (
        'RULE-MAINT-08', '高压检修未断电验电严禁回填放行',
        'KB_MAINT_SOP', '机务技规〔2025〕08号 第2条',
        '高压互锁排查操作前必须断开 MSD 手动维护开关并验电确认直流母线电压降至 36V 以下，绝缘阻值复测不低于 500MΩ 方可签字放行。',
        '(#form.busVoltageV != null && #form.busVoltageV > 36) || (#form.insulationMohm != null && #form.insulationMohm < 500)',
        'HARD_BLOCK', 'ACTION_REPAIR_FEEDBACK',
        '触发红线 [RULE-MAINT-08]：直流母线电压高于 36V 或绝缘阻值低于 500MΩ，不符合高压安全放行标准！',
        'ACTIVE', 'TRANSIT', 'Incident', 'KB-MAINT-001', 1, 'SYSTEM'
    ),
    (
        'RULE-FIN-06', '单笔抢修预估费用超 5 万元须集团财审会签',
        'KB_FIN_SECRET', '交集财密〔2026〕01号 第6条',
        '二级单位场站应急抢修单笔预估处置成本超过 50,000 元的，须经集团财务部与审计风控部联合线上复核并附三家比价依据。',
        '#form.estimatedCost != null && #form.estimatedCost > 50000 && (#user == null || !#user.roleCodes.contains(''CONFIG_ADMIN''))',
        'WARN_CONFIRM', 'ACTION_DISPATCH_WORKORDER',
        '触发预警 [RULE-FIN-06]：单笔处置预估成本超过 50,000 元，需附三家比价说明并抄送集团财审风控复核！',
        'ACTIVE', 'GENERAL', 'Incident', 'KB-FIN-002', 1, 'SYSTEM'
    ),
    (
        'RULE-BUS-18', '高峰停运滞留超 30 人须 15 分钟内启动应急转运',
        'KB_BUS_SAFE', '交集安字〔2026〕12号 第18条',
        '主干线单车故障滞留乘客超过 30 人时，须在接报后 5 分钟内完成双方案比选并 15 分钟内完成乘客转运与顶班派单。',
        '#incident.affectedPassengers != null && #incident.affectedPassengers > 30 && #incident.severity == ''HIGH''',
        'WARN_CONFIRM', 'ACTION_DISPATCH_WORKORDER',
        '触发预警 [RULE-BUS-18]：受影响乘客超 30 人，请优先启用方案 A 备车顶班并在 15 分钟内完成现场转运！',
        'ACTIVE', 'TRANSIT', 'Incident', 'KB-BUS-002', 1, 'SYSTEM'
    )
ON CONFLICT (rule_code) DO NOTHING;

-- 8. 同步默认角色 KB-ACL 授权（保持 KB_FIN_SECRET 仅集团监管与管理员可见）
UPDATE sys_role
SET default_kb_ids = '["KB_BUS_SAFE", "KB_OA_HR", "KB_WATER_OPS", "KB_ENERGY_CHARGE", "KB_SAFETY_EMERG"]'::jsonb,
    updated_at = NOW()
WHERE role_code = 'DEPOT_DISPATCHER'
  AND default_kb_ids = '["KB_BUS_SAFE", "KB_OA_HR", "KB_WATER_OPS"]'::jsonb;

UPDATE sys_role
SET default_kb_ids = '["KB_MAINT_SOP", "KB_OA_HR", "KB_ENERGY_CHARGE", "KB_SAFETY_EMERG"]'::jsonb,
    updated_at = NOW()
WHERE role_code = 'FIELD_MECHANIC'
  AND default_kb_ids = '["KB_MAINT_SOP", "KB_OA_HR"]'::jsonb;

UPDATE sys_role
SET default_kb_ids = '["KB_BUS_SAFE", "KB_OA_HR", "KB_MAINT_SOP", "KB_WATER_OPS", "KB_FIN_SECRET", "KB_ENERGY_CHARGE", "KB_SAFETY_EMERG", "KB_PARK_FACILITY"]'::jsonb,
    updated_at = NOW()
WHERE role_code = 'GROUP_SUPERVISOR'
  AND default_kb_ids = '["KB_BUS_SAFE", "KB_OA_HR", "KB_MAINT_SOP", "KB_WATER_OPS", "KB_FIN_SECRET"]'::jsonb;

UPDATE sys_perm_policy
SET allowed_kb_ids = '["KB_BUS_SAFE", "KB_OA_HR", "KB_WATER_OPS", "KB_ENERGY_CHARGE", "KB_SAFETY_EMERG"]'::jsonb,
    updated_at = NOW()
WHERE user_code = 'EMP_ZHANG'
  AND allowed_kb_ids = '["KB_BUS_SAFE", "KB_OA_HR", "KB_WATER_OPS"]'::jsonb;

UPDATE sys_perm_policy
SET allowed_kb_ids = '["KB_MAINT_SOP", "KB_OA_HR", "KB_ENERGY_CHARGE", "KB_SAFETY_EMERG"]'::jsonb,
    updated_at = NOW()
WHERE user_code = 'EMP_LI'
  AND allowed_kb_ids = '["KB_MAINT_SOP", "KB_OA_HR"]'::jsonb;

UPDATE sys_perm_policy
SET allowed_kb_ids = '["KB_BUS_SAFE", "KB_OA_HR", "KB_MAINT_SOP", "KB_WATER_OPS", "KB_FIN_SECRET", "KB_ENERGY_CHARGE", "KB_SAFETY_EMERG", "KB_PARK_FACILITY"]'::jsonb,
    updated_at = NOW()
WHERE user_code = 'EMP_WANG'
  AND allowed_kb_ids = '["KB_BUS_SAFE", "KB_OA_HR", "KB_MAINT_SOP", "KB_WATER_OPS", "KB_FIN_SECRET"]'::jsonb;
