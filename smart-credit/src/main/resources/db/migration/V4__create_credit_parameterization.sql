-- Parametrização de Tipos de Crédito e Produtos de Crédito (Actuador único: Banco Smart)
-- Inspirado no modelo SNCB (CREDIT_TYPE + CREDIT), adaptado exclusivamente para o Banco Smart.

CREATE TABLE IF NOT EXISTS credit_types (
    id BIGSERIAL PRIMARY KEY,
    code VARCHAR(40) NOT NULL UNIQUE,
    description VARCHAR(120) NOT NULL,
    reference_interest_rate NUMERIC(6,2) NOT NULL,
    minimum_amortization_time INT NOT NULL,
    maximum_amortization_time INT NOT NULL,
    maximum_effort_rate NUMERIC(5,2) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS credit_products (
    id BIGSERIAL PRIMARY KEY,
    code VARCHAR(50) NOT NULL UNIQUE,
    description VARCHAR(150) NOT NULL,
    credit_type_id BIGINT NOT NULL REFERENCES credit_types(id),
    interest_rate NUMERIC(6,2) NOT NULL,
    minimum_principal NUMERIC(14,2) NOT NULL,
    maximum_principal NUMERIC(14,2) NOT NULL,
    minimum_payment_period INT NOT NULL,
    maximum_payment_period INT NOT NULL,
    insurance_percent NUMERIC(6,2) NOT NULL DEFAULT 1.50,
    stamp_duty_percent NUMERIC(6,2) NOT NULL DEFAULT 0.50,
    processing_fee_percent NUMERIC(6,2) NOT NULL DEFAULT 1.00,
    physical_guarantee_threshold NUMERIC(14,2) NOT NULL DEFAULT 750000.00,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- Tipos de Crédito pré-parametrizados do Banco Smart
INSERT INTO credit_types (code, description, reference_interest_rate, minimum_amortization_time, maximum_amortization_time, maximum_effort_rate, active)
VALUES
    ('CONSUMO', 'Crédito Consumo', 22.50, 6, 60, 35.00, TRUE),
    ('AUTOMOVEL', 'Crédito Automóvel', 20.00, 12, 72, 40.00, TRUE),
    ('HABITACAO', 'Crédito Habitação', 18.50, 12, 120, 45.00, TRUE),
    ('EMPREENDEDOR', 'Crédito Empreendedor', 24.00, 12, 72, 45.00, TRUE),
    ('VIAGEM', 'Crédito Viagem & Formação', 21.00, 6, 36, 35.00, TRUE);

-- Produtos de Crédito pré-parametrizados (Actuador único: Banco Smart)
INSERT INTO credit_products (
    code, description, credit_type_id, interest_rate,
    minimum_principal, maximum_principal,
    minimum_payment_period, maximum_payment_period,
    insurance_percent, stamp_duty_percent, processing_fee_percent,
    physical_guarantee_threshold, active
)
VALUES
    ('SMART_CONSUMO_FAE', 'Smart Consumo Consignado FAE',
        (SELECT id FROM credit_types WHERE code = 'CONSUMO'),
        22.50, 25000.00, 1500000.00, 6, 60, 1.50, 0.50, 1.00, 750000.00, TRUE),
    ('SMART_CONSUMO_EXPRESS', 'Smart Express Curto Prazo',
        (SELECT id FROM credit_types WHERE code = 'CONSUMO'),
        20.50, 10000.00, 250000.00, 6, 24, 1.00, 0.50, 0.75, 750000.00, TRUE),
    ('SMART_AUTO', 'Smart Auto FAE',
        (SELECT id FROM credit_types WHERE code = 'AUTOMOVEL'),
        20.00, 150000.00, 3500000.00, 12, 72, 1.75, 0.50, 1.25, 1000000.00, TRUE),
    ('SMART_HABITACAO', 'Smart Casa Própria',
        (SELECT id FROM credit_types WHERE code = 'HABITACAO'),
        18.50, 300000.00, 6000000.00, 12, 120, 1.20, 0.50, 1.00, 1500000.00, TRUE),
    ('SMART_EMPREENDEDOR', 'Smart Empreendedor FAE',
        (SELECT id FROM credit_types WHERE code = 'EMPREENDEDOR'),
        24.00, 100000.00, 3000000.00, 12, 72, 1.50, 0.50, 1.50, 1000000.00, TRUE),
    ('SMART_VIAGEM', 'Smart Viagem & Formação',
        (SELECT id FROM credit_types WHERE code = 'VIAGEM'),
        21.00, 20000.00, 500000.00, 6, 36, 1.00, 0.50, 0.75, 750000.00, TRUE);
