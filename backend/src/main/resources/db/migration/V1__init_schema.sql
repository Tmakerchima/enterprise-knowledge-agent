-- Enterprise Knowledge Agent Initial Schema (PostgreSQL 16 + H2 PostgreSQL compatibility)

CREATE TABLE workspaces (
    id UUID PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    slug VARCHAR(120) NOT NULL UNIQUE,
    plan VARCHAR(50) NOT NULL DEFAULT 'ENTERPRISE',
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE users (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    email VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    full_name VARCHAR(150) NOT NULL,
    role VARCHAR(30) NOT NULL,
    department VARCHAR(50) NOT NULL DEFAULT 'GENERAL',
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_users_workspace_id ON users(workspace_id);

CREATE TABLE documents (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    uploaded_by UUID NOT NULL REFERENCES users(id),
    title VARCHAR(300) NOT NULL,
    file_name VARCHAR(300) NOT NULL,
    content_type VARCHAR(150) NOT NULL,
    file_extension VARCHAR(20) NOT NULL,
    file_size BIGINT NOT NULL,
    storage_path VARCHAR(500) NOT NULL,
    content_hash VARCHAR(64) NOT NULL,
    access_level VARCHAR(30) NOT NULL DEFAULT 'ALL_EMPLOYEES',
    category VARCHAR(100) NOT NULL DEFAULT 'GENERAL',
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    chunk_count INTEGER NOT NULL DEFAULT 0,
    page_count INTEGER NOT NULL DEFAULT 0,
    error_message TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_documents_workspace_hash UNIQUE (workspace_id, content_hash)
);
CREATE INDEX idx_documents_workspace_status ON documents(workspace_id, status);
CREATE INDEX idx_documents_workspace_access ON documents(workspace_id, access_level);

CREATE TABLE document_chunks (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    document_id UUID NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    chunk_index INTEGER NOT NULL,
    page_number INTEGER NOT NULL DEFAULT 1,
    section_title VARCHAR(300),
    paragraph_index INTEGER NOT NULL DEFAULT 0,
    content TEXT NOT NULL,
    token_count INTEGER NOT NULL DEFAULT 0,
    access_level VARCHAR(30) NOT NULL,
    category VARCHAR(100) NOT NULL,
    embedding_json TEXT,
    embedding_model VARCHAR(120),
    embedding_dimensions INTEGER NOT NULL DEFAULT 0,
    metadata_json TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_chunks_workspace_doc ON document_chunks(workspace_id, document_id);
CREATE INDEX idx_chunks_workspace_access ON document_chunks(workspace_id, access_level);

CREATE TABLE conversations (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    title VARCHAR(300) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_conversations_workspace_user ON conversations(workspace_id, user_id, updated_at DESC);

CREATE TABLE messages (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    conversation_id UUID NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
    role VARCHAR(30) NOT NULL,
    content TEXT NOT NULL,
    grounded BOOLEAN NOT NULL DEFAULT TRUE,
    confidence_score DOUBLE PRECISION,
    citations_json TEXT,
    agent_run_id UUID,
    token_count INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_messages_conversation ON messages(conversation_id, created_at ASC);

CREATE TABLE retrieval_logs (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id),
    conversation_id UUID,
    query_text TEXT NOT NULL,
    retrieval_mode VARCHAR(30) NOT NULL,
    category_filter VARCHAR(100),
    top_k INTEGER NOT NULL,
    result_count INTEGER NOT NULL,
    top_score DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    grounded BOOLEAN NOT NULL DEFAULT TRUE,
    latency_ms BIGINT NOT NULL,
    retrieved_chunk_ids_json TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_retrieval_logs_workspace_created ON retrieval_logs(workspace_id, created_at DESC);

CREATE TABLE agent_runs (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id),
    conversation_id UUID REFERENCES conversations(id) ON DELETE SET NULL,
    idempotency_key VARCHAR(128),
    query_text TEXT NOT NULL,
    state VARCHAR(40) NOT NULL,
    previous_state VARCHAR(40),
    current_step VARCHAR(120),
    plan_json TEXT,
    checkpoint_json TEXT,
    final_answer TEXT,
    grounded BOOLEAN NOT NULL DEFAULT TRUE,
    confidence_score DOUBLE PRECISION,
    citations_json TEXT,
    interrupt_requested BOOLEAN NOT NULL DEFAULT FALSE,
    error_code VARCHAR(80),
    error_message TEXT,
    total_latency_ms BIGINT NOT NULL DEFAULT 0,
    prompt_tokens INTEGER NOT NULL DEFAULT 0,
    completion_tokens INTEGER NOT NULL DEFAULT 0,
    estimated_cost_usd NUMERIC(12, 6) NOT NULL DEFAULT 0.0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    completed_at TIMESTAMP WITH TIME ZONE
);
CREATE INDEX idx_agent_runs_workspace_created ON agent_runs(workspace_id, created_at DESC);
CREATE INDEX idx_agent_runs_workspace_idem ON agent_runs(workspace_id, idempotency_key);

CREATE TABLE agent_step_traces (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    agent_run_id UUID NOT NULL REFERENCES agent_runs(id) ON DELETE CASCADE,
    step_order INTEGER NOT NULL,
    from_state VARCHAR(40),
    to_state VARCHAR(40) NOT NULL,
    step_name VARCHAR(120) NOT NULL,
    tool_name VARCHAR(100),
    input_json TEXT,
    output_json TEXT,
    status VARCHAR(30) NOT NULL,
    retry_count INTEGER NOT NULL DEFAULT 0,
    latency_ms BIGINT NOT NULL DEFAULT 0,
    error_message TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_step_traces_run_order ON agent_step_traces(agent_run_id, step_order ASC);

CREATE TABLE approval_requests (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    agent_run_id UUID NOT NULL REFERENCES agent_runs(id) ON DELETE CASCADE,
    requested_by UUID NOT NULL REFERENCES users(id),
    tool_name VARCHAR(100) NOT NULL,
    action_summary VARCHAR(500) NOT NULL,
    tool_arguments_json TEXT NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    decided_by UUID REFERENCES users(id),
    decision_comment TEXT,
    result_json TEXT,
    decided_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_approvals_workspace_status ON approval_requests(workspace_id, status, created_at DESC);

CREATE TABLE api_usage_logs (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    user_id UUID REFERENCES users(id),
    run_id UUID,
    operation VARCHAR(50) NOT NULL,
    provider VARCHAR(50) NOT NULL,
    model_name VARCHAR(120) NOT NULL,
    prompt_tokens INTEGER NOT NULL DEFAULT 0,
    completion_tokens INTEGER NOT NULL DEFAULT 0,
    total_tokens INTEGER NOT NULL DEFAULT 0,
    estimated_cost_usd NUMERIC(12, 6) NOT NULL DEFAULT 0.0,
    latency_ms BIGINT NOT NULL DEFAULT 0,
    success BOOLEAN NOT NULL DEFAULT TRUE,
    error_code VARCHAR(80),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_api_usage_workspace_created ON api_usage_logs(workspace_id, created_at DESC);

CREATE TABLE idempotency_records (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id),
    idempotency_key VARCHAR(128) NOT NULL,
    endpoint VARCHAR(120) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    response_status INTEGER NOT NULL,
    response_body TEXT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_idempotency_scope UNIQUE (workspace_id, user_id, idempotency_key, endpoint)
);
