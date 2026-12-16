CREATE TABLE IF NOT EXISTS support_agents (
    id BIGSERIAL PRIMARY KEY,
    agent_code VARCHAR(32) NOT NULL UNIQUE,
    full_name VARCHAR(150) NOT NULL,
    nuit VARCHAR(20) NOT NULL,
    province VARCHAR(80) NOT NULL,
    authorized_device_id VARCHAR(120) NOT NULL,
    contract_end_date DATE NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_support_agents_code ON support_agents(agent_code);
