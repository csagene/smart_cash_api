CREATE TABLE document_submissions (
    id                 BIGSERIAL PRIMARY KEY,
    application_id     VARCHAR(40)  NOT NULL,
    nuit               VARCHAR(20)  NOT NULL,
    document_type      VARCHAR(40)  NOT NULL,
    original_filename  VARCHAR(255) NOT NULL,
    content_type       VARCHAR(100),
    file_size_bytes    BIGINT       NOT NULL,
    sha256_checksum    VARCHAR(64)  NOT NULL,
    ged_document_id    VARCHAR(80)  NOT NULL,
    ged_status         VARCHAR(30)  NOT NULL,
    uploaded_by        VARCHAR(60),
    uploaded_at        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_doc_sub_app_id ON document_submissions(application_id);
CREATE INDEX idx_doc_sub_nuit ON document_submissions(nuit);

CREATE TABLE aml_kyc_screenings (
    id                 BIGSERIAL PRIMARY KEY,
    aml_reference_id   VARCHAR(60)  NOT NULL UNIQUE,
    application_id     VARCHAR(40),
    nuit               VARCHAR(20)  NOT NULL,
    status             VARCHAR(30)  NOT NULL,
    risk_level         VARCHAR(20)  NOT NULL,
    pep_flag           BOOLEAN      NOT NULL DEFAULT FALSE,
    sanctions_match    BOOLEAN      NOT NULL DEFAULT FALSE,
    notes              VARCHAR(255),
    screened_at        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_aml_nuit ON aml_kyc_screenings(nuit);
