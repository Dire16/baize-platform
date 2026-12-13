-- Each batch freezes its published fields. Answers belong to individual inbox tasks.
CREATE TABLE form_distribution (
    batch_id UUID PRIMARY KEY,
    sender_code VARCHAR(64) NOT NULL REFERENCES sys_user_org(user_code),
    request_id VARCHAR(64) NOT NULL,
    fingerprint VARCHAR(64) NOT NULL,
    action_code VARCHAR(64) NOT NULL,
    org_code VARCHAR(64) NOT NULL,
    form_snapshot JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE(sender_code, request_id)
);
ALTER TABLE collaboration_task
    ADD COLUMN form_batch UUID REFERENCES form_distribution(batch_id),
    ADD COLUMN form_answers JSONB,
    ADD CONSTRAINT form_task_once UNIQUE(form_batch, recipient_code),
    ADD CONSTRAINT form_answer_state CHECK (
        (form_batch IS NULL AND form_answers IS NULL) OR
        (form_batch IS NOT NULL AND (completed_at IS NULL) = (form_answers IS NULL))
    );

-- A ready-to-try template for the demo administrator. Never overwrite configured forms.
WITH added AS (
    INSERT INTO onto_object_type(type_code,type_name,industry_domain,role_view_config,field_schema)
    VALUES ('StaffProfileCollection','员工基础信息采集','GENERAL',
        '{"CONFIG_ADMIN":{"actions":["ACTION_STAFF_PROFILE_COLLECTION"]}}',
        '[{"key":"education","label":"学历","type":"enum"},
          {"key":"school","label":"毕业院校","type":"text"},
          {"key":"major","label":"专业","type":"text"},
          {"key":"joinedOn","label":"入职日期","type":"date"}]')
    ON CONFLICT DO NOTHING RETURNING type_code
)
INSERT INTO action_definition(action_code,action_name,target_object_type,form_schema)
SELECT 'ACTION_STAFF_PROFILE_COLLECTION','员工基础信息采集表',type_code,
       '{"collectionOnly":true,"fields":[
         {"name":"education","label":"学历","type":"enum","required":true,"options":["高中及以下","中专","大专","本科","硕士","博士","其他"]},
         {"name":"school","label":"毕业院校","type":"text"},
         {"name":"major","label":"专业","type":"text"},
         {"name":"joinedOn","label":"入职日期","type":"date","required":true}
       ]}'::jsonb FROM added ON CONFLICT DO NOTHING;
