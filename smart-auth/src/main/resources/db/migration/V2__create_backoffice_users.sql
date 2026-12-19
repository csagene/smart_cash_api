CREATE TABLE IF NOT EXISTS backoffice_users (
    id BIGSERIAL PRIMARY KEY,
    username VARCHAR(60) NOT NULL UNIQUE,
    full_name VARCHAR(120) NOT NULL,
    email VARCHAR(120) NOT NULL UNIQUE,
    phone_number VARCHAR(30),
    role VARCHAR(40) NOT NULL,
    department VARCHAR(80),
    password_hash VARCHAR(128) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- Utilizadores iniciais do Portal Web Backoffice (SHA-256 com salt fixo de aplicação)
-- admin / SmartAdmin@2026
-- analista / SmartAnalista@2026
INSERT INTO backoffice_users (username, full_name, email, phone_number, role, department, password_hash, active)
VALUES
    ('admin', 'Administrador Banco Smart', 'admin@bancosmart.co.mz', '258840000001', 'ROLE_ADMIN', 'Direcção de Sistemas',
     '63499351d45da487e235d1f4c9becfbec3b6455256baf717e0ed0a697eff592e', TRUE),
    ('analista', 'Analista de Crédito Banco Smart', 'analista@bancosmart.co.mz', '258840000002', 'ROLE_BANK_OFFICER', 'Mesa de Crédito FAE',
     'e5520a842a6c0fee803a5b5eff03aa8a6dfc77b1bf1782876ce02467afa7e36b', TRUE);
