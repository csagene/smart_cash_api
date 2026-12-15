CREATE TABLE IF NOT EXISTS rate_parameters (
    id BIGSERIAL PRIMARY KEY,
    product_code VARCHAR(40) NOT NULL UNIQUE,
    annual_rate_percent NUMERIC(6,2) NOT NULL,
    insurance_percent NUMERIC(6,2) NOT NULL DEFAULT 1.50,
    stamp_duty_percent NUMERIC(6,2) NOT NULL DEFAULT 0.50,
    physical_guarantee_threshold NUMERIC(14,2) NOT NULL DEFAULT 750000.00,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO rate_parameters (product_code, annual_rate_percent, insurance_percent, stamp_duty_percent, physical_guarantee_threshold)
VALUES ('CONSIGNADO_FAE_DEFAULT', 22.50, 1.50, 0.50, 750000.00);

CREATE TABLE IF NOT EXISTS credit_applications (
    id BIGSERIAL PRIMARY KEY,
    application_id VARCHAR(40) NOT NULL UNIQUE,
    idempotency_key VARCHAR(120) UNIQUE,
    nuit VARCHAR(20) NOT NULL,
    operation_type VARCHAR(30) NOT NULL DEFAULT 'NEW_LOAN',
    requested_amount_mzn NUMERIC(14,2) NOT NULL,
    term_months INT NOT NULL,
    monthly_installment_mzn NUMERIC(14,2) NOT NULL,
    disbursement_channel VARCHAR(30) NOT NULL,
    destination_reference VARCHAR(80) NOT NULL,
    agent_code VARCHAR(32),
    mrf_reference VARCHAR(60),
    web_approval_token VARCHAR(80),
    requires_physical_guarantee BOOLEAN NOT NULL DEFAULT FALSE,
    physical_guarantee_confirmed BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(40) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
