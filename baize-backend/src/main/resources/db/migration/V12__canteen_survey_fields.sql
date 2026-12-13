-- Repair the original generated schema only. Preserve the published draft as historical evidence.
UPDATE action_definition
SET form_schema = form_schema || jsonb_build_object(
      'collectionOnly',true,'autoFields',jsonb_build_array('targetCode','surveyWeek'),
      'fields',jsonb_build_array((form_schema->'fields'->2) || '{"type":"textarea"}'::jsonb)),
    updated_at=now()
WHERE action_code='ACTION_SUBMIT_CANTEEN_SURVEY' AND target_object_type='CafeteriaSurvey'
  AND action_name='提交食堂问卷'
  AND form_schema->'fields' = '[
    {"name":"targetCode","type":"string","label":"问卷编号","required":true,"defaultValue":""},
    {"name":"surveyWeek","type":"string","label":"用餐周次","required":true,"defaultValue":""},
    {"name":"feeling","type":"string","label":"本周饭菜感受","required":true,"defaultValue":""}
  ]'::jsonb;

-- Each existing task keeps its original ID, sender, recipient and answers.
UPDATE form_distribution
SET form_snapshot = form_snapshot || jsonb_build_object(
      'autoFields',jsonb_build_array('targetCode','surveyWeek'),
      'fields',jsonb_build_array((form_snapshot->'fields'->2) || '{"type":"textarea"}'::jsonb))
WHERE action_code='ACTION_SUBMIT_CANTEEN_SURVEY' AND form_snapshot->>'actionName'='提交食堂问卷'
  AND form_snapshot->'fields' = '[
    {"name":"targetCode","type":"text","label":"问卷编号","required":true,"ask":false,"options":[]},
    {"name":"surveyWeek","type":"text","label":"用餐周次","required":true,"ask":false,"options":[]},
    {"name":"feeling","type":"text","label":"本周饭菜感受","required":true,"ask":false,"options":[]}
  ]'::jsonb;
