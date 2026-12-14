CREATE TABLE workspace_project (
    id UUID PRIMARY KEY,
    owner_code VARCHAR(64) NOT NULL REFERENCES sys_user_org(user_code),
    scope_id TEXT NOT NULL,
    name VARCHAR(60) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX workspace_project_name ON workspace_project(owner_code, scope_id, lower(name));

CREATE TABLE workspace_chat (
    id UUID PRIMARY KEY,
    owner_code VARCHAR(64) NOT NULL REFERENCES sys_user_org(user_code),
    scope_id TEXT NOT NULL,
    project_id UUID REFERENCES workspace_project(id) ON DELETE SET NULL,
    name VARCHAR(100) NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX workspace_chat_recent ON workspace_chat(owner_code, scope_id, updated_at DESC);

CREATE TABLE workspace_turn (
    position BIGSERIAL PRIMARY KEY,
    chat_id UUID NOT NULL REFERENCES workspace_chat(id) ON DELETE CASCADE,
    turn_id UUID NOT NULL,
    transcript JSONB NOT NULL,
    UNIQUE (chat_id, turn_id)
);
