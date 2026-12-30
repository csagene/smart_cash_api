ALTER TABLE credit_applications ADD COLUMN IF NOT EXISTS bank_reference VARCHAR(40);
ALTER TABLE credit_applications ADD COLUMN IF NOT EXISTS gateway_business_code VARCHAR(80);
ALTER TABLE credit_applications ADD COLUMN IF NOT EXISTS fixation_gateway_status VARCHAR(40) NOT NULL DEFAULT 'NOT_SENT';
ALTER TABLE credit_applications ADD COLUMN IF NOT EXISTS fixation_status_code VARCHAR(16);
ALTER TABLE credit_applications ADD COLUMN IF NOT EXISTS fixation_gateway_message VARCHAR(500);
ALTER TABLE credit_applications ADD COLUMN IF NOT EXISTS fixation_start_date VARCHAR(10);
ALTER TABLE credit_applications ADD COLUMN IF NOT EXISTS fixation_end_date VARCHAR(10);
ALTER TABLE credit_applications ADD COLUMN IF NOT EXISTS fixation_submitted_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE credit_applications ADD COLUMN IF NOT EXISTS fixation_responded_at TIMESTAMP WITH TIME ZONE;
