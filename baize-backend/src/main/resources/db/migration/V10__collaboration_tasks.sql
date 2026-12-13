CREATE TABLE collaboration_task (
    task_code VARCHAR(48) PRIMARY KEY,
    sender_code VARCHAR(64) NOT NULL REFERENCES sys_user_org(user_code),
    recipient_code VARCHAR(64) NOT NULL REFERENCES sys_user_org(user_code),
    request_id VARCHAR(64) NOT NULL,
    content VARCHAR(2000) NOT NULL,
    result VARCHAR(2000),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    started_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    UNIQUE (sender_code, request_id),
    CHECK (sender_code <> recipient_code),
    CHECK ((completed_at IS NULL) = (result IS NULL))
);
CREATE INDEX collaboration_task_recipient ON collaboration_task(recipient_code, completed_at, created_at DESC);
CREATE INDEX collaboration_task_sender ON collaboration_task(sender_code, created_at DESC);

-- 只补充示例岗位已配置的工单视图，保留客户自定义的字段限制。
UPDATE onto_object_type t
SET role_view_config = t.role_view_config || COALESCE((SELECT jsonb_object_agg(v.role_code,jsonb_set(t.role_view_config->v.role_code, '{visibleFields}',
    (v.original::jsonb || '["estimatedRecoveryTime"]'::jsonb)))
FROM (VALUES
    ('DEPOT_DISPATCHER','["assetCode","lineOrZone","faultSummary","affectedPassengers","backupAsset","estimatedCost","repairProgress"]'),
    ('FIELD_MECHANIC','["assetCode","faultCode","faultSummary","dispatchNote","repairProgress"]'),
    ('GROUP_SUPERVISOR','["assetCode","lineOrZone","faultSummary","affectedPassengers","estimatedCost","repairProgress"]'),
    ('CONFIG_ADMIN','["assetCode","lineOrZone","faultCode","faultSummary","affectedPassengers","backupAsset","estimatedCost","dispatchNote","repairProgress"]')
) AS v(role_code,original)
WHERE t.role_view_config->v.role_code->'visibleFields'=v.original::jsonb),'{}'::jsonb) WHERE t.type_code='Incident';

