-- The numeric id separates a new rule from a deleted rule that reused the same code.
CREATE TABLE rule_revision (
    rule_id BIGINT NOT NULL,
    version INTEGER NOT NULL,
    snapshot JSONB NOT NULL,
    replaced_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (rule_id,version)
);

CREATE FUNCTION baize_record_rule_revision() RETURNS trigger AS $$
BEGIN
    INSERT INTO rule_revision(rule_id, version, snapshot)
    VALUES (OLD.id, OLD.rule_version, to_jsonb(OLD));
    NEW.rule_version := OLD.rule_version + 1;
    NEW.updated_at := NOW();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER rule_revision_before_update BEFORE UPDATE ON rule_definition
FOR EACH ROW EXECUTE FUNCTION baize_record_rule_revision();

CREATE INDEX extraction_owner_history ON extraction_draft(created_by,id DESC);
CREATE INDEX active_rule_action_domain ON rule_definition(bound_action_code,industry_domain,target_object_type)
WHERE status='ACTIVE';
