CREATE TABLE IF NOT EXISTS disbursements (
    id BIGSERIAL PRIMARY KEY,
    disbursement_id VARCHAR(40) NOT NULL UNIQUE,
    idempotency_key VARCHAR(120) NOT NULL UNIQUE,
    application_id VARCHAR(40) NOT NULL,
    fae_nuit VARCHAR(20) NOT NULL,
    channel VARCHAR(30) NOT NULL,
    destination_reference VARCHAR(80) NOT NULL,
    amount_mzn NUMERIC(14,2) NOT NULL,
    status VARCHAR(40) NOT NULL,
    processed_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
