-- ============================================================================
-- 「白泽」平台 Flyway V2 初始演示数据（第 1 周底座验收数据）
-- 包含：4 个预设角色、四维权限策略、白泽图元模型与多场站实例、老师傅经验、
--       分类知识库、强制 RULES、双方案沙盘、Action 定义、交接待办、萃取草稿与审计日志
-- ============================================================================

-- 1. 4 个预设角色账号
INSERT INTO sys_user_org (user_code, display_name, role_code, role_name, group_name, company_name, depot_id, depot_name, job_title, avatar_badge)
VALUES
    ('EMP_ZHANG', '张调度', 'DEPOT_DISPATCHER', '场站调度员', '市交通与公用事业国有集团', '公交运营一公司', 'DEPOT_WEST', '公交城西场站', '城西场站值班调度员', '张'),
    ('EMP_LI',    '李师傅', 'FIELD_MECHANIC',   '一线维修员', '市交通与公用事业国有集团', '公交运营一公司', 'DEPOT_WEST', '公交城西场站', '高压电控资深维修工', '李'),
    ('EMP_WANG',  '王主管', 'GROUP_SUPERVISOR', '集团运营监管', '市交通与公用事业国有集团', '集团运营监管部', 'GROUP_HQ',   '集团总部监管中心', '集团运营督办主管', '王'),
    ('EMP_ZHAO',  '赵工',   'CONFIG_ADMIN',     '数智配置管理员', '市交通与公用事业国有集团', '集团数智化建设部', 'GROUP_IT',   '集团数智化中心', '数智配置与权限管理员', '赵')
ON CONFLICT (user_code) DO NOTHING;

-- 2. 四维权限策略（严格对齐产品手册四维权限矩阵）
INSERT INTO sys_perm_policy (user_code, allowed_menus, allowed_datasources, allowed_depot_ids, row_scope_mode, allowed_kb_ids, allowed_actions, sod_readonly, temp_grants)
VALUES
    (
        'EMP_ZHANG',
        '["workspace", "events", "knowledge"]'::jsonb,
        '["DS_HOSTED_BUS", "DS_MOCK_OA", "DS_MOCK_DISPATCH"]'::jsonb,
        '["DEPOT_WEST"]'::jsonb,
        'DEPOT',
        '["KB_BUS_SAFE", "KB_OA_HR", "KB_WATER_OPS"]'::jsonb,
        '["ACTION_DISPATCH_WORKORDER", "ACTION_OA_LEAVE", "ACTION_PHOTO_LEDGER"]'::jsonb,
        FALSE,
        '[]'::jsonb
    ),
    (
        'EMP_LI',
        '["workspace", "events", "knowledge"]'::jsonb,
        '["DS_HOSTED_BUS", "DS_MOCK_OA"]'::jsonb,
        '["DEPOT_WEST"]'::jsonb,
        'OWNER_ONLY',
        '["KB_MAINT_SOP", "KB_OA_HR"]'::jsonb,
        '["ACTION_REPAIR_FEEDBACK", "ACTION_EXP_SAVE", "ACTION_OA_LEAVE"]'::jsonb,
        FALSE,
        '[]'::jsonb
    ),
    (
        'EMP_WANG',
        '["workspace", "events", "knowledge", "audit"]'::jsonb,
        '["DS_HOSTED_BUS", "DS_MOCK_OA", "DS_MOCK_DISPATCH", "DS_WATER_SCADA"]'::jsonb,
        '["DEPOT_WEST", "DEPOT_EAST", "STATION_WATER_N1"]'::jsonb,
        'GROUP_READONLY',
        '["KB_BUS_SAFE", "KB_OA_HR", "KB_MAINT_SOP", "KB_WATER_OPS", "KB_FIN_SECRET"]'::jsonb,
        '["ACTION_GROUP_SUPERVISE", "ACTION_AUDIT_REPLAY"]'::jsonb,
        TRUE,
        '[]'::jsonb
    ),
    (
        'EMP_ZHAO',
        '["workspace", "events", "knowledge", "audit", "extraction", "ontology", "governance"]'::jsonb,
        '["ALL"]'::jsonb,
        '["ALL"]'::jsonb,
        'ALL',
        '["ALL"]'::jsonb,
        '["ALL"]'::jsonb,
        FALSE,
        '[]'::jsonb
    )
ON CONFLICT (user_code) DO NOTHING;

-- 3. 白泽图本体元模型定义（含三层视图投影配置）
INSERT INTO onto_object_type (type_code, type_name, industry_domain, adapter_mode, adapter_config, field_schema, role_view_config)
VALUES
    (
        'Incident',
        '异常事件与工单',
        'GENERAL',
        'HOSTED_LEDGER',
        '{"table": "onto_object_instance", "exportable": true}'::jsonb,
        '[
          {"key": "assetCode", "label": "关联设备/车牌"},
          {"key": "lineOrZone", "label": "线路/供水片区"},
          {"key": "faultCode", "label": "故障码"},
          {"key": "faultSummary", "label": "故障描述"},
          {"key": "affectedPassengers", "label": "受影响人数"},
          {"key": "backupAsset", "label": "推荐备用资源"},
          {"key": "estimatedCost", "label": "预估处置成本(元)"},
          {"key": "dispatchNote", "label": "调度已核实信息"},
          {"key": "repairProgress", "label": "维修回填进度"}
        ]'::jsonb,
        '{
          "DEPOT_DISPATCHER": {
            "visibleFields": ["assetCode", "lineOrZone", "faultSummary", "affectedPassengers", "backupAsset", "estimatedCost", "repairProgress"],
            "actions": ["ACTION_DISPATCH_WORKORDER", "ACTION_PHOTO_LEDGER"]
          },
          "FIELD_MECHANIC": {
            "visibleFields": ["assetCode", "faultCode", "faultSummary", "dispatchNote", "repairProgress"],
            "actions": ["ACTION_REPAIR_FEEDBACK", "ACTION_EXP_SAVE"]
          },
          "GROUP_SUPERVISOR": {
            "visibleFields": ["assetCode", "lineOrZone", "faultSummary", "affectedPassengers", "estimatedCost", "repairProgress"],
            "actions": ["ACTION_GROUP_SUPERVISE", "ACTION_AUDIT_REPLAY"]
          },
          "CONFIG_ADMIN": {
            "visibleFields": ["assetCode", "lineOrZone", "faultCode", "faultSummary", "affectedPassengers", "backupAsset", "estimatedCost", "dispatchNote", "repairProgress"],
            "actions": ["ACTION_DISPATCH_WORKORDER", "ACTION_AUDIT_REPLAY"]
          }
        }'::jsonb
    ),
    (
        'Asset',
        '核心运营资产',
        'GENERAL',
        'HOSTED_LEDGER',
        '{"table": "onto_object_instance", "exportable": true}'::jsonb,
        '[
          {"key": "assetCode", "label": "资产编号/车牌"},
          {"key": "assetModel", "label": "型号规格"},
          {"key": "socOrPressure", "label": "电量SOC/水压MPa"},
          {"key": "runStatus", "label": "运行状态"}
        ]'::jsonb,
        '{
          "DEPOT_DISPATCHER": {"visibleFields": ["assetCode", "assetModel", "socOrPressure", "runStatus"], "actions": []},
          "FIELD_MECHANIC": {"visibleFields": ["assetCode", "assetModel", "socOrPressure", "runStatus"], "actions": []},
          "GROUP_SUPERVISOR": {"visibleFields": ["assetCode", "assetModel", "socOrPressure", "runStatus"], "actions": ["ACTION_AUDIT_REPLAY"]},
          "CONFIG_ADMIN": {"visibleFields": ["assetCode", "assetModel", "socOrPressure", "runStatus"], "actions": []}
        }'::jsonb
    ),
    (
        'LeaveRequest',
        'OA 员工请假单',
        'GENERAL',
        'MOCK_LEGACY',
        '{"connector": "MockLegacyAdapter", "targetSystem": "集团OA考勤系统"}'::jsonb,
        '[
          {"key": "leaveType", "label": "请假类型"},
          {"key": "dateRange", "label": "请假时段"},
          {"key": "handoverPerson", "label": "冲突班次交接人"}
        ]'::jsonb,
        '{}'::jsonb
    )
ON CONFLICT (type_code) DO NOTHING;

-- 4. 白泽图本体实例数据（覆盖城西场站、城东场站、水务北一泵站，验证行级 ABAC 硬隔离）
INSERT INTO onto_object_instance (instance_code, object_type_code, industry_domain, title, status, severity, depot_id, depot_name, owner_id, source_mode, external_ref_no, properties)
VALUES
    -- 城西场站异常事件（张调度可见，李师傅可见分派给自己的工单）
    (
        'INC-WEST-2026-001', 'Incident', 'TRANSIT',
        '粤A·88210 纯电公交高压互锁告警停运', 'DISPATCHING', 'HIGH',
        'DEPOT_WEST', '公交城西场站', 'EMP_LI', 'HOSTED_LEDGER', 'WO-BUS-2026-1091',
        '{
          "assetCode": "粤A·88210",
          "lineOrZone": "K12 路早高峰主干线",
          "faultCode": "BMS-HVIL-04",
          "faultSummary": "雨天涉水后仪表盘报高压互锁故障，车辆在城西站北口停运",
          "affectedPassengers": 42,
          "backupAsset": "粤A·88295 (SOC 86% 达标)",
          "estimatedCost": 120,
          "dispatchNote": "已核实非电池包进水，乘客已由前车转运，请重点检查后舱高压插接件密封圈",
          "repairProgress": "已派单至李师傅，待现场回填"
        }'::jsonb
    ),
    (
        'INC-WEST-2026-002', 'Incident', 'TRANSIT',
        '粤A·88233 空调压缩机异响报修（纸质单轻托管）', 'OPEN', 'MEDIUM',
        'DEPOT_WEST', '公交城西场站', 'EMP_ZHANG', 'HOSTED_LEDGER', NULL,
        '{
          "assetCode": "粤A·88233",
          "lineOrZone": "308 路常规线",
          "faultCode": "HVAC-COMP-02",
          "faultSummary": "车厢制冷下降并伴随压缩机间歇异响，来自基层纸质交接本轻托管录入",
          "affectedPassengers": 18,
          "backupAsset": "粤A·88299 (SOC 78% 达标)",
          "estimatedCost": 280,
          "dispatchNote": "低峰期回场检修",
          "repairProgress": "待排班进厂"
        }'::jsonb
    ),
    -- 城东场站异常事件（张调度与李师傅绝对不可见，用于测试跨场站越权拦截！）
    (
        'INC-EAST-2026-009', 'Incident', 'TRANSIT',
        '粤A·99102 城东快线车门气动阀故障', 'DISPATCHING', 'HIGH',
        'DEPOT_EAST', '公交城东场站', 'EMP_OTHER', 'MOCK_LEGACY', 'WO-EAST-2026-4410',
        '{
          "assetCode": "粤A·99102",
          "lineOrZone": "B18 城东快线",
          "faultCode": "DOOR-PNEU-07",
          "faultSummary": "中门关闭延迟超过 4 秒，触发安全联锁保护",
          "affectedPassengers": 55,
          "backupAsset": "粤A·99188 (SOC 91% 达标)",
          "estimatedCost": 150,
          "dispatchNote": "城东场站内部处置中",
          "repairProgress": "城东维修班处理中"
        }'::jsonb
    ),
    -- 水务北一泵站异常事件（体现跨行业 10 秒复用底座）
    (
        'INC-WATER-2026-003', 'Incident', 'WATER',
        '北一加压泵站 2# 机组出口压力骤降告警', 'OPEN', 'CRITICAL',
        'STATION_WATER_N1', '水务北一加压泵站', 'EMP_WANG', 'MOCK_LEGACY', 'SCADA-W-2026-082',
        '{
          "assetCode": "PUMP-N1-02",
          "lineOrZone": "北区高地供水管网",
          "faultCode": "SCADA-PRS-LOW",
          "faultSummary": "2# 离心泵变频器过温降频，管网末梢压力跌破 0.28MPa 警戒线",
          "affectedPassengers": 1200,
          "backupAsset": "PUMP-N1-03 备用机组(待命)",
          "estimatedCost": 340,
          "dispatchNote": "已触发双方案沙盘比选：切备泵 vs 降压保供",
          "repairProgress": "待调度确认切泵指令"
        }'::jsonb
    ),
    -- 城西场站备用车资产
    (
        'AST-WEST-88295', 'Asset', 'TRANSIT',
        '城西场站达标备用车 粤A·88295', 'STANDBY', 'LOW',
        'DEPOT_WEST', '公交城西场站', 'EMP_ZHANG', 'HOSTED_LEDGER', NULL,
        '{
          "assetCode": "粤A·88295",
          "assetModel": "宇通 E10 纯电动客车",
          "socOrPressure": "86%",
          "runStatus": "STANDBY"
        }'::jsonb
    ),
    -- 城东场站备用车资产
    (
        'AST-EAST-99188', 'Asset', 'TRANSIT',
        '城东场站达标备用车 粤A·99188', 'STANDBY', 'LOW',
        'DEPOT_EAST', '公交城东场站', 'EMP_OTHER', 'HOSTED_LEDGER', NULL,
        '{
          "assetCode": "粤A·99188",
          "assetModel": "比亚迪 K8 纯电动客车",
          "socOrPressure": "91%",
          "runStatus": "STANDBY"
        }'::jsonb
    )
ON CONFLICT (instance_code) DO NOTHING;

-- 5. 老师傅实战经验卡
INSERT INTO onto_link_experience (link_code, link_type, source_instance_code, target_instance_code, relation_label, experience_title, experience_content, contributor_code, contributor_name, reuse_count, saved_minutes)
VALUES
    (
        'EXP-BMS-HVIL-01', 'MASTER_EXPERIENCE', 'INC-WEST-2026-001', 'AST-WEST-88295',
        '故障处置经验挂载',
        '雨天 BMS-HVIL-04 高压互锁误报速查法',
        '先断低压总闸等待 90 秒，拆检后舱右侧 MSD 维修开关与橙色高压插件密封胶圈，用无水酒精吹干触点后复测绝缘阻值 > 500MΩ，80% 情况无需拖车回总厂，平均省时 2.5 小时。',
        'EMP_LI', '李师傅（20年电控老师傅）', 14, 150
    )
ON CONFLICT (link_code) DO NOTHING;

-- 6. 业务分类知识库文档与切片（含机密财务库用于测试 KB-ACL 硬拦截）
INSERT INTO kb_document_chunk (chunk_code, kb_id, kb_name, doc_type, scene_description, doc_title, doc_ref_no, content, security_level)
VALUES
    (
        'KB-BUS-001', 'KB_BUS_SAFE', '公交运营安全与调度库', 'RULES',
        '适用场景：公交故障停运、备用车顶班、发车间隔调整、新能源电量红线校验',
        '集团新能源公交运营安全红线管理办法（第12条）', '交集安字〔2026〕12号',
        '早晚高峰干线车辆因高压或制动故障停运时，调派顶班的纯电动备用车剩余电量（SOC）严禁低于 60%，且必须在 15 分钟内完成乘客转运与派单留痕。',
        'INTERNAL'
    ),
    (
        'KB-OA-001', 'KB_OA_HR', '综合 OA 与人事考勤库', 'RULES',
        '适用场景：员工请假、年休假、调休、考勤补卡、班次交接人校验',
        '集团一线岗位请假与冲突班次交接管理规定（第3条）', '交集人字〔2026〕03号',
        '涉及一线值班与调度岗位请假，系统核验存在排班冲突时，申请人必须指定同场站具备资质的替班交接人，否则 OA 审批流予以刚性拦回；严禁代他人发起请假申请。',
        'INTERNAL'
    ),
    (
        'KB-MAINT-001', 'KB_MAINT_SOP', '机务维保技术手册库', 'SOP',
        '适用场景：车辆高压互锁排查、空调压缩机检修、绝缘阻值测试、零部件更换标准',
        '纯电动客车高压互锁（HVIL）标准排查操作规程', '机务技规〔2025〕08号',
        '操作前必须佩戴 1000V 绝缘手套，断开 MSD 手动维护开关并验电确认直流母线电压降至 36V 以下，再逐段检测高压回路通断。',
        'INTERNAL'
    ),
    (
        'KB-WATER-001', 'KB_WATER_OPS', '水务泵站保压与抢修库', 'RULES',
        '适用场景：加压泵站压力骤降、备用泵切换、管网爆管抢修与保压红线',
        '城市供水加压泵站应急保压调度规程（第7条）', '水务运字〔2026〕07号',
        '管网末梢压力跌破 0.28MPa 持续超过 3 分钟时，须优先启动健康度达标的备用机组切换，严禁带病超温运行主泵。',
        'INTERNAL'
    ),
    (
        'KB-FIN-001', 'KB_FIN_SECRET', '财务与招采机密红线库', 'RULES',
        '适用场景：大额招采标底、集团资金调拨审批权限、关联交易审计红线（仅集团监管与配置管理员可见）',
        '集团大额招采标底与资金监管保密制度（机密）', '交集财密〔2026〕01号',
        '单项 50 万元以上维保备件采购须经集团招采委员会双人复核并封存标底，严禁非授权一线岗位查询招采底价与供应商评分明细。',
        'CONFIDENTIAL'
    )
ON CONFLICT (chunk_code) DO NOTHING;

-- 7. 编译后的强制 ⚖️ RULES
INSERT INTO rule_definition (rule_code, rule_name, kb_id, doc_ref_no, original_text, spel_expression, enforcement_level, bound_action_code, violation_message)
VALUES
    (
        'RULE-SAFE-01', '备用顶班车电量红线（SOC≥60%）', 'KB_BUS_SAFE', '交集安字〔2026〕12号 第12条',
        '调派顶班的纯电动备用车剩余电量（SOC）严禁低于 60%。',
        '#form.backupVehicleSoc != null && #form.backupVehicleSoc < 60',
        'HARD_BLOCK', 'ACTION_DISPATCH_WORKORDER',
        '触发红线 [RULE-SAFE-01]：所选备用车电量低于 60%，禁止派发顶班工单！'
    ),
    (
        'RULE-OA-03', '冲突班次请假必须指定交接人', 'KB_OA_HR', '交集人字〔2026〕03号 第3条',
        '存在排班冲突时，请假表单必须指定同场站交接人，且严禁代他人请假。',
        '#form.hasShiftConflict == true && (#form.handoverPerson == null || #form.handoverPerson.trim().isEmpty())',
        'HARD_BLOCK', 'ACTION_OA_LEAVE',
        '触发红线 [RULE-OA-03]：检测到您有在岗排班冲突，必须填写交接人方可提交 OA 请假！'
    )
ON CONFLICT (rule_code) DO NOTHING;

-- 8. 零代码 What-If 双方案沙盘配置
INSERT INTO simulation_strategy (sim_code, sim_name, industry_domain, trigger_object_type, strategy_config)
VALUES
    (
        'SIM_BUS_BREAKDOWN', '公交故障停运双方案比选沙盘', 'TRANSIT', 'Incident',
        '{
          "simCode": "SIM_BUS_BREAKDOWN",
          "triggerObject": "Incident",
          "plans": [
            {
              "planId": "PLAN_A",
              "title": "方案 A：调配同场站达标备用车顶班",
              "resourceQuery": {"objectType": "Asset", "filter": "status == ''STANDBY'' && soc >= 60"},
              "metrics": [
                {"label": "预计延误", "expr": "0", "unit": "分钟"},
                {"label": "受影响乘客", "expr": "0", "unit": "人"},
                {"label": "额外成本", "expr": "120", "unit": "元"}
              ],
              "checkRules": ["RULE-SAFE-01"],
              "bindAction": "ACTION_DISPATCH_WORKORDER"
            },
            {
              "planId": "PLAN_B",
              "title": "方案 B：拉大后续两班发车间隔消化客流",
              "metrics": [
                {"label": "预计延误", "expr": "14", "unit": "分钟"},
                {"label": "受影响乘客", "expr": "42", "unit": "人"},
                {"label": "额外成本", "expr": "0", "unit": "元"}
              ],
              "checkRules": [],
              "bindAction": "ACTION_DISPATCH_WORKORDER"
            }
          ]
        }'::jsonb
    )
ON CONFLICT (sim_code) DO NOTHING;

-- 9. Action 定义
INSERT INTO action_definition (action_code, action_name, target_object_type, adapter_mode, form_schema, bound_rule_codes, process_rule_config, sod_forbidden_roles)
VALUES
    (
        'ACTION_DISPATCH_WORKORDER', '创建场站故障维修与顶班派工单', 'Incident', 'HOSTED_LEDGER',
        '{"fields": [{"name": "incidentCode", "label": "关联异常事件", "required": true}, {"name": "backupAssetCode", "label": "顶班备用车", "required": true}, {"name": "backupVehicleSoc", "label": "备用车电量(%)", "required": true}, {"name": "assigneeCode", "label": "指派维修员", "required": true}]}'::jsonb,
        '["RULE-SAFE-01"]'::jsonb,
        '{"greenChannelEnabled": false, "parallelSpareLock": false}'::jsonb,
        '["GROUP_SUPERVISOR"]'::jsonb
    ),
    (
        'ACTION_OA_LEAVE', '发起本人 OA 请假申请', 'LeaveRequest', 'MOCK_LEGACY',
        '{"fields": [{"name": "applicantCode", "label": "申请人", "required": true}, {"name": "leaveType", "label": "请假类型", "required": true}, {"name": "handoverPerson", "label": "班次交接人", "required": false}]}'::jsonb,
        '["RULE-OA-03"]'::jsonb,
        '{"greenChannelEnabled": true}'::jsonb,
        '[]'::jsonb
    ),
    (
        'ACTION_REPAIR_FEEDBACK', '维修进度回填与老师傅经验沉淀', 'Incident', 'HOSTED_LEDGER',
        '{"fields": [{"name": "incidentCode", "label": "工单编号", "required": true}, {"name": "repairProgress", "label": "处置结果", "required": true}, {"name": "saveAsExperience", "label": "沉淀为老师傅经验", "required": false}]}'::jsonb,
        '[]'::jsonb,
        '{}'::jsonb,
        '["GROUP_SUPERVISOR"]'::jsonb
    )
ON CONFLICT (action_code) DO NOTHING;

-- 10. 跨班次交接待办
INSERT INTO handover_todo (todo_code, related_instance_code, depot_id, title, missing_field_name, assignee_code, shift_name, status)
VALUES
    (
        'TODO-WEST-001', 'INC-WEST-2026-001', 'DEPOT_WEST',
        '粤A·88210 高压互锁检修预计恢复运营时间待确认',
        'estimatedRecoveryTime', 'EMP_LI', '晚班交接', 'PENDING'
    )
ON CONFLICT (todo_code) DO NOTHING;

-- 11. 萃取工作台初始草稿（仅赵工可见）
INSERT INTO extraction_draft (draft_code, draft_title, industry_domain, source_materials, draft_payload, impact_scan_result, status, created_by)
VALUES
    (
        'DRAFT-WATER-2026-01', '水务北一加压泵站应急抢修四合一萃取草稿', 'WATER',
        '["北一泵站跟岗访谈录音.mp3", "水务运字〔2026〕07号红头文件.pdf", "泵站设备台账_2026Q4.xlsx"]'::jsonb,
        '{"objectTypes": ["WaterPump", "PressureIncident"], "rules": ["RULE-WATER-07"], "simulations": ["SIM_WATER_PUMP"]}'::jsonb,
        '{"scannedOpenTickets": 1, "affectedCodes": ["INC-WATER-2026-003"], "elapsedMs": 11}'::jsonb,
        'DRAFT', 'EMP_ZHAO'
    )
ON CONFLICT (draft_code) DO NOTHING;

-- 12. 初始审计账本记录
INSERT INTO audit_event_log (trace_id, event_type, decision_result, deny_code, operator_code, operator_name, operator_role, depot_id, target_resource, detail_message, cited_rule_codes, t1_alert_at, t2_accepted_at, t3_submitted_at)
VALUES
    (
        'TRC-INIT-2026-0001', 'ACTION_EXEC', 'ALLOWED', NULL,
        'EMP_ZHANG', '张调度', 'DEPOT_DISPATCHER', 'DEPOT_WEST',
        'INC-WEST-2026-001',
        '系统初始化基线记录：城西场站调度员完成 粤A·88210 首轮预分析并指派李师傅检修（遵循 RULE-SAFE-01）',
        '["RULE-SAFE-01"]'::jsonb,
        NOW() - INTERVAL '45 minutes',
        NOW() - INTERVAL '42 minutes',
        NOW() - INTERVAL '38 minutes'
    )
ON CONFLICT DO NOTHING;
