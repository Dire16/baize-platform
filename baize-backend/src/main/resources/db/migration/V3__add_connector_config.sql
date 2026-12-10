-- ============================================================================
-- 「白泽」平台 Flyway V3：外部已有系统接口配置表（与未建设系统轻托管建模严格分离）
-- ============================================================================

CREATE TABLE IF NOT EXISTS sys_connector_config (
    id                  BIGSERIAL PRIMARY KEY,
    connector_code      VARCHAR(64)  NOT NULL UNIQUE,
    connector_name      VARCHAR(128) NOT NULL,
    system_category     VARCHAR(32)  NOT NULL DEFAULT 'ERP',         -- OA / HR / DISPATCH / MAINTENANCE / SCADA / ERP / CUSTOM
    protocol            VARCHAR(32)  NOT NULL DEFAULT 'REST_API',    -- REST_API / DB_READONLY_VIEW / WEBHOOK_PUSH
    access_mode         VARCHAR(32)  NOT NULL DEFAULT 'BIDIRECTIONAL', -- BIDIRECTIONAL / READ_ONLY
    base_url            VARCHAR(256) NOT NULL,
    query_endpoint      VARCHAR(256) NOT NULL,
    write_endpoint      VARCHAR(256),
    auth_type           VARCHAR(32)  NOT NULL DEFAULT 'BEARER_TOKEN', -- BEARER_TOKEN / APP_KEY_SECRET / BASIC_AUTH / DB_VIEW
    bound_object_type   VARCHAR(64)  NOT NULL DEFAULT 'Incident',
    field_mappings      JSONB        NOT NULL DEFAULT '[]'::jsonb,
    masked_fields       JSONB        NOT NULL DEFAULT '[]'::jsonb,
    timeout_ms          INTEGER      NOT NULL DEFAULT 5000,
    status              VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    description         TEXT,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

COMMENT ON TABLE sys_connector_config IS '外部已有业务系统接口连接器配置表（模式一：配置接口、字段映射、脱敏规则并自动生成标准接入文档）';

INSERT INTO sys_connector_config (
    connector_code, connector_name, system_category, protocol, access_mode,
    base_url, query_endpoint, write_endpoint, auth_type, bound_object_type,
    field_mappings, masked_fields, timeout_ms, description
)
VALUES
    (
        'CONN_OA_LEAVE', '企业 OA 审批系统', 'OA', 'REST_API', 'BIDIRECTIONAL',
        'https://oa.corp-group.internal/api/v2',
        'GET /leave/records?applicantCode={userCode}',
        'POST /leave/submit',
        'BEARER_TOKEN', 'LeaveRequest',
        '[
          {"externalField": "emp_no", "ontoField": "applicantCode", "label": "申请人工号", "transform": "direct"},
          {"externalField": "vacation_type", "ontoField": "leaveType", "label": "请假类型", "transform": "enum_map"},
          {"externalField": "leave_range", "ontoField": "dateRange", "label": "请假时段", "transform": "direct"},
          {"externalField": "backup_emp", "ontoField": "handoverPerson", "label": "班次交接人", "transform": "direct"}
        ]'::jsonb,
        '["idCardNo", "mobilePhone"]'::jsonb,
        5000,
        '对接集团现有 OA 审批中心，支持假期单据查询与幂等写回（写回返回正式 OA 流程单号）。'
    ),
    (
        'CONN_HR_ATTENDANCE', 'HR 考勤与假期余额系统', 'HR', 'DB_READONLY_VIEW', 'READ_ONLY',
        'jdbc:postgresql://hr-db.corp-group.internal:5432/hr_core',
        'SELECT emp_no, annual_left_days, shift_conflict_flag FROM v_baize_hr_leave_balance WHERE emp_no = :userCode',
        NULL,
        'DB_VIEW', 'LeaveRequest',
        '[
          {"externalField": "emp_no", "ontoField": "applicantCode", "label": "员工编号", "transform": "direct"},
          {"externalField": "annual_left_days", "ontoField": "remainingDays", "label": "剩余年假天数", "transform": "number"},
          {"externalField": "shift_conflict_flag", "ontoField": "hasShiftConflict", "label": "是否排班冲突", "transform": "boolean"}
        ]'::jsonb,
        '["baseSalary", "bankAccount", "idCardNo"]'::jsonb,
        3000,
        '通过只读视图抽取员工假期余额与排班冲突标记，薪资与身份证字段在连接器层强制屏蔽。'
    ),
    (
        'CONN_BUS_DISPATCH', '公交智能排班调度系统', 'DISPATCH', 'REST_API', 'BIDIRECTIONAL',
        'https://dispatch.transit.internal/openapi/v1',
        'GET /vehicles/standby?depotId={depotId}&minSoc=60',
        'POST /dispatch/backup-assign',
        'APP_KEY_SECRET', 'Asset',
        '[
          {"externalField": "plate_no", "ontoField": "assetCode", "label": "车牌号", "transform": "direct"},
          {"externalField": "depot_code", "ontoField": "depotId", "label": "所属场站编码", "transform": "abac_key"},
          {"externalField": "battery_soc", "ontoField": "socOrPressure", "label": "剩余电量 SOC", "transform": "percent"},
          {"externalField": "vehicle_status", "ontoField": "runStatus", "label": "运行状态", "transform": "enum_map"}
        ]'::jsonb,
        '["driverPhone"]'::jsonb,
        4000,
        '准实时拉取各场站纯电备用车电量与待命状态，按场站 ABAC 隔离并支持顶班指令回写。'
    ),
    (
        'CONN_MAINT_EAM', '机务报修与维保系统 (EAM)', 'MAINTENANCE', 'REST_API', 'BIDIRECTIONAL',
        'https://eam.transit.internal/api/v1',
        'GET /workorders?depotId={depotId}&assignee={userCode}',
        'POST /workorders/create-or-update',
        'APP_KEY_SECRET', 'Incident',
        '[
          {"externalField": "wo_no", "ontoField": "externalRefNo", "label": "机务工单号", "transform": "direct"},
          {"externalField": "bus_plate", "ontoField": "assetCode", "label": "故障车牌", "transform": "direct"},
          {"externalField": "fault_code", "ontoField": "faultCode", "label": "故障码", "transform": "direct"},
          {"externalField": "repair_note", "ontoField": "repairProgress", "label": "维修回填进度", "transform": "direct"}
        ]'::jsonb,
        '["supplierQuotePrice"]'::jsonb,
        5000,
        '双向对接机务维保系统，支持工单查重、派工建单及维修进度回写。'
    ),
    (
        'CONN_WATER_SCADA', '水务泵站 SCADA 监测系统', 'SCADA', 'WEBHOOK_PUSH', 'BIDIRECTIONAL',
        'https://scada.water-group.internal/api/v1',
        'GET /stations/{depotId}/pumps/telemetry',
        'POST /stations/pump-switch-order',
        'BEARER_TOKEN', 'Incident',
        '[
          {"externalField": "pump_tag", "ontoField": "assetCode", "label": "泵站机组编号", "transform": "direct"},
          {"externalField": "outlet_mpa", "ontoField": "pressureMpa", "label": "出口水压(MPa)", "transform": "number"},
          {"externalField": "alarm_desc", "ontoField": "faultSummary", "label": "告警描述", "transform": "direct"}
        ]'::jsonb,
        '["plcRawToken"]'::jsonb,
        4000,
        '接入水务泵站出口压力告警 Webhook 与遥测查询，支持切备泵抢修工单写回。'
    )
ON CONFLICT (connector_code) DO NOTHING;
