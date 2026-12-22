ALTER TABLE sources
    ADD COLUMN registry_no          INT UNIQUE,
    ADD COLUMN company_or_publisher VARCHAR(300),
    ADD COLUMN title                VARCHAR(500),
    ADD COLUMN doc_type             VARCHAR(50),
    ADD COLUMN period               VARCHAR(300),
    ADD COLUMN url                  TEXT,
    ADD COLUMN local_filename       VARCHAR(300),
    ADD COLUMN notes                TEXT;
