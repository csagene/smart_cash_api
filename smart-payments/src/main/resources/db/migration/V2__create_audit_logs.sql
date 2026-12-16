CREATE TABLE IF NOT EXISTS audit_logs (
    id BIGSERIAL PRIMARY KEY,
    sequence_num BIGINT NOT NULL UNIQUE,
    previous_hash VARCHAR(64) NOT NULL,
    entry_hash VARCHAR(64) NOT NULL UNIQUE,
    service_name VARCHAR(60) NOT NULL,
    action VARCHAR(80) NOT NULL,
    actor_id VARCHAR(60) NOT NULL,
    actor_role VARCHAR(40),
    nuit VARCHAR(20),
    reference_id VARCHAR(60),
    ip_address VARCHAR(45),
    device_fingerprint VARCHAR(120),
    summary VARCHAR(500),
    recorded_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
