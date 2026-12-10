-- ============================================================================
-- 「白泽」平台 Flyway V5：业务本体 AI 语义路由层 + 显式本体关系元模型 (Link Type)
-- ============================================================================

-- 1. 元本体表补充大模型语义路由元数据（业务场景描述 + 一线口语别名）
ALTER TABLE onto_object_type
    ADD COLUMN IF NOT EXISTS scene_description TEXT NOT NULL DEFAULT '';

ALTER TABLE onto_object_type
    ADD COLUMN IF NOT EXISTS aliases JSONB NOT NULL DEFAULT '[]'::jsonb;

COMMENT ON COLUMN onto_object_type.scene_description IS '业务定义与适用问法描述（供大模型语义路由识别该本体）';
COMMENT ON COLUMN onto_object_type.aliases IS '一线口语别名/同义词数组 JSONB（如 ["故障车","报修","停运","告警"]）';

-- 2. 动态动作表补充自然语言触发语义（场景描述 + 意图短语）
ALTER TABLE action_definition
    ADD COLUMN IF NOT EXISTS scene_description TEXT NOT NULL DEFAULT '';

ALTER TABLE action_definition
    ADD COLUMN IF NOT EXISTS trigger_intents JSONB NOT NULL DEFAULT '[]'::jsonb;

COMMENT ON COLUMN action_definition.scene_description IS '动作适用场景说明（供大模型判断是否需要推送此动态表单）';
COMMENT ON COLUMN action_definition.trigger_intents IS '自然语言触发意图短语数组 JSONB（如 ["派单","顶班","请假"]）';

-- 3. 新建显式本体关系元模型表（Link Type：替代硬编码图谱，驱动白泽图与多跳查询）
CREATE TABLE IF NOT EXISTS onto_link_type (
    id                  BIGSERIAL PRIMARY KEY,
    link_code           VARCHAR(64)  NOT NULL UNIQUE,
    link_name           VARCHAR(128) NOT NULL,
    source_object_type  VARCHAR(64)  NOT NULL REFERENCES onto_object_type(type_code) ON DELETE CASCADE,
    target_object_type  VARCHAR(64)  NOT NULL REFERENCES onto_object_type(type_code) ON DELETE CASCADE,
    cardinality         VARCHAR(32)  NOT NULL DEFAULT 'MANY_TO_ONE', -- ONE_TO_ONE / MANY_TO_ONE / ONE_TO_MANY / MANY_TO_MANY
    join_rule           JSONB        NOT NULL DEFAULT '{}'::jsonb,   -- 关联规则（源字段、目标字段、作用域、过滤条件）
    semantic_desc       TEXT         NOT NULL DEFAULT '',            -- 供大模型理解关系语义的说明
    status              VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_onto_link_type_src ON onto_link_type (source_object_type);
CREATE INDEX IF NOT EXISTS idx_onto_link_type_tgt ON onto_link_type (target_object_type);

COMMENT ON TABLE onto_link_type IS '白泽图显式本体关系元模型（定义对象间多跳关联规则与大模型关系语义）';

-- 4. 补齐内置元本体的 AI 语义描述、口语别名与标准化带类型 field_schema
UPDATE onto_object_type
SET scene_description = '用于记录与查询公交车辆故障、停运告警、水务泵站压力异常、基层纸质报修单及维修派工进度等异常事件台账。当员工提到某车牌/泵站故障、报修、停运、告警或查处置方案时命中本本体。',
    aliases = '["异常事件","故障单","报修","工单","停运","告警","趴窝","掉压","抢修"]'::jsonb,
    field_schema = '[
      {"key": "assetCode", "label": "关联设备/车牌", "type": "string", "searchable": true, "unit": ""},
      {"key": "lineOrZone", "label": "线路/供水片区", "type": "string", "searchable": true, "unit": ""},
      {"key": "faultCode", "label": "故障码", "type": "string", "searchable": true, "unit": ""},
      {"key": "faultSummary", "label": "故障描述", "type": "string", "searchable": true, "unit": ""},
      {"key": "affectedPassengers", "label": "受影响人数", "type": "number", "searchable": false, "unit": "人"},
      {"key": "backupAsset", "label": "推荐备用资源", "type": "string", "searchable": true, "unit": ""},
      {"key": "estimatedCost", "label": "预估处置成本", "type": "number", "searchable": false, "unit": "元"},
      {"key": "dispatchNote", "label": "调度已核实信息", "type": "string", "searchable": false, "unit": ""},
      {"key": "repairProgress", "label": "维修回填进度", "type": "string", "searchable": true, "unit": ""}
    ]'::jsonb,
    updated_at = NOW()
WHERE type_code = 'Incident' AND (scene_description = '' OR aliases = '[]'::jsonb);

UPDATE onto_object_type
SET scene_description = '用于查询各场站/泵站核心运营资产、纯电备用车剩余电量（SOC）、备用机组健康度与待命状态。当员工查询备用车、顶班车、车牌状态、电量是否达标或可用泵站机组时命中本本体。',
    aliases = '["运营资产","备用车","顶班车","公交车","车牌","电量","SOC","水泵","备用机组"]'::jsonb,
    field_schema = '[
      {"key": "assetCode", "label": "资产编号/车牌", "type": "string", "searchable": true, "unit": ""},
      {"key": "assetModel", "label": "型号规格", "type": "string", "searchable": true, "unit": ""},
      {"key": "socOrPressure", "label": "电量SOC/水压", "type": "number", "searchable": true, "unit": "% / MPa"},
      {"key": "runStatus", "label": "运行状态", "type": "enum", "searchable": true, "enumValues": [
        {"value": "STANDBY", "label": "待命可用"},
        {"value": "RUNNING", "label": "运营中"},
        {"value": "MAINTENANCE", "label": "维保检修中"}
      ]}
    ]'::jsonb,
    updated_at = NOW()
WHERE type_code = 'Asset' AND (scene_description = '' OR aliases = '[]'::jsonb);

UPDATE onto_object_type
SET scene_description = '用于查询员工年休假、调休、事假病假申请记录、假期余额与排班冲突交接人信息。当员工提到请假、休年假、倒休、考勤审批或替班交接人时命中本本体。',
    aliases = '["请假单","年休假","年假","调休","考勤","OA请假","休假申请"]'::jsonb,
    field_schema = '[
      {"key": "leaveType", "label": "请假类型", "type": "enum", "searchable": true, "enumValues": [
        {"value": "ANNUAL", "label": "年休假"},
        {"value": "COMP_OFF", "label": "调休"},
        {"value": "SICK", "label": "病假"},
        {"value": "PERSONAL", "label": "事假"}
      ]},
      {"key": "dateRange", "label": "请假时段", "type": "string", "searchable": true, "unit": ""},
      {"key": "handoverPerson", "label": "冲突班次交接人", "type": "string", "searchable": true, "unit": ""}
    ]'::jsonb,
    updated_at = NOW()
WHERE type_code = 'LeaveRequest' AND (scene_description = '' OR aliases = '[]'::jsonb);

-- 5. 补齐内置 Action 的自然语言触发意图与场景描述
UPDATE action_definition
SET scene_description = '针对故障停运或异常告警事件，创建维修与备用资源顶班派工单，提交前自动执行 RULE-SAFE-01 电量红线与场站归属校验。',
    trigger_intents = '["派单","创建工单","调备用车","安排顶班","派维修工","切备泵抢修"]'::jsonb,
    updated_at = NOW()
WHERE action_code = 'ACTION_DISPATCH_WORKORDER' AND (scene_description = '' OR trigger_intents = '[]'::jsonb);

UPDATE action_definition
SET scene_description = '面向员工本人发起 OA 假期申请，自动带入剩余年假余额并依据 RULE-OA-03 强校验冲突班次交接人，严禁代他人发起。',
    trigger_intents = '["请假","请年假","休年假","走OA审批","申请调休"]'::jsonb,
    updated_at = NOW()
WHERE action_code = 'ACTION_OA_LEAVE' AND (scene_description = '' OR trigger_intents = '[]'::jsonb);

UPDATE action_definition
SET scene_description = '一线维修员回填现场排查与处置进度，并支持一键将排障秘籍沉淀挂载为老师傅实战经验卡。',
    trigger_intents = '["回填进度","维修反馈","完工闭环","沉淀老师傅经验","记录排障方法"]'::jsonb,
    updated_at = NOW()
WHERE action_code = 'ACTION_REPAIR_FEEDBACK' AND (scene_description = '' OR trigger_intents = '[]'::jsonb);

-- 6. 初始化 3 条核心显式本体关系（Link Type）
INSERT INTO onto_link_type (
    link_code, link_name, source_object_type, target_object_type, cardinality, join_rule, semantic_desc, status
)
VALUES
    (
        'LINK_INCIDENT_ASSET',
        '故障事件关联核心资产',
        'Incident',
        'Asset',
        'MANY_TO_ONE',
        '{"sourceField": "assetCode", "targetField": "assetCode", "scope": "SAME_DEPOT"}'::jsonb,
        '将异常告警/故障事件关联到发生故障的具体车辆或泵站机组，用于查询该设备的型号、电量或历史状态。',
        'ACTIVE'
    ),
    (
        'LINK_INCIDENT_STANDBY_ASSET',
        '故障事件匹配同场站备用资源',
        'Incident',
        'Asset',
        'MANY_TO_MANY',
        '{"sourceField": "depotId", "targetField": "depotId", "targetFilter": "runStatus == ''STANDBY''", "scope": "SAME_DEPOT"}'::jsonb,
        '根据异常事件所属场站，检索同场站内处于待命状态（STANDBY）且达标的可调度备用车或备用泵，用于双方案沙盘比选与顶班派单。',
        'ACTIVE'
    ),
    (
        'LINK_ASSET_INCIDENT_HISTORY',
        '资产历史异常与维保记录',
        'Asset',
        'Incident',
        'ONE_TO_MANY',
        '{"sourceField": "assetCode", "targetField": "assetCode", "scope": "SAME_DEPOT", "orderBy": "created_at DESC"}'::jsonb,
        '从车辆/设备资产反查其历史报修记录、高频故障码与已挂起工单，辅助排查重复性隐患。',
        'ACTIVE'
    )
ON CONFLICT (link_code) DO NOTHING;
