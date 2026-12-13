-- Upgrade the original example only. Preserve forms already replaced by administrators.
UPDATE action_definition
SET adapter_mode = 'HTTP_REST',
    scene_description = '为当前登录人申请休假。按本人提供的起止日期或开始日期和时长填写，假别由本人选择。',
    form_schema = '{
      "connectorCode":"CONN_OA_LEAVE",
      "dateRange":true,
      "fields":[
        {"name":"startDate","label":"开始日期","type":"date","required":true,"ask":true},
        {"name":"endDate","label":"结束日期","type":"date","required":true,"ask":true},
        {"name":"period","label":"时段","type":"enum","required":true,"enumValues":[
          {"value":"FULL","label":"全天"},{"value":"AM","label":"上午"},{"value":"PM","label":"下午"}]},
        {"name":"leaveType","label":"假别","required":true},
        {"name":"reason","label":"请假事由","type":"textarea","required":true},
        {"name":"handoverPerson","label":"交接人工号","required":false}
      ]
    }'::jsonb,
    updated_at = NOW()
WHERE action_code='ACTION_OA_LEAVE' AND target_object_type='LeaveRequest'
  AND adapter_mode='MOCK_LEGACY'
  AND form_schema='{"fields":[{"name":"applicantCode","label":"申请人","required":true},{"name":"leaveType","label":"请假类型","required":true},{"name":"handoverPerson","label":"班次交接人","required":false}]}'::jsonb;

UPDATE sys_connector_config
SET field_mappings = field_mappings || '[{"externalField":"reason","ontoField":"reason","label":"请假事由","transform":"direct"}]'::jsonb
WHERE connector_code='CONN_OA_LEAVE' AND bound_object_type='LeaveRequest'
  AND NOT field_mappings @> '[{"ontoField":"reason"}]'::jsonb;
