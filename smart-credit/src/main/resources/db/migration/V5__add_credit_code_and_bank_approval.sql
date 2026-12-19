ALTER TABLE credit_applications ADD COLUMN IF NOT EXISTS credit_code VARCHAR(80);
ALTER TABLE credit_applications ADD COLUMN IF NOT EXISTS product_code VARCHAR(50);
ALTER TABLE credit_applications ADD COLUMN IF NOT EXISTS credit_code_validated BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE credit_applications ADD COLUMN IF NOT EXISTS bank_approved_by VARCHAR(60);
ALTER TABLE credit_applications ADD COLUMN IF NOT EXISTS bank_approved_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE credit_applications ADD COLUMN IF NOT EXISTS bank_decision_notes VARCHAR(500);
