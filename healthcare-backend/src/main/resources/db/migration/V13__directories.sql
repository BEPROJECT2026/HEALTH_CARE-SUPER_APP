ALTER TABLE hospitals
    ADD COLUMN specializations TEXT,
    ADD COLUMN emergency_phone VARCHAR(50),
    ADD COLUMN has_emergency BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN has_icu BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN postal_code VARCHAR(20);

-- Manually maintained by verified hospital staff. Not a reservation system.
CREATE TABLE hospital_bed_inventory (
    hospital_id BIGINT NOT NULL REFERENCES hospitals(id),
    bed_type VARCHAR(20) NOT NULL CHECK (bed_type IN ('ICU', 'GENERAL', 'EMERGENCY')),
    total_beds INT NOT NULL CHECK (total_beds >= 0),
    available_beds INT NOT NULL CHECK (available_beds >= 0),
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by_user_id BIGINT REFERENCES users(id),
    PRIMARY KEY (hospital_id, bed_type),
    CONSTRAINT chk_beds_available CHECK (available_beds <= total_beds)
);

CREATE TABLE blood_banks (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    address TEXT NOT NULL,
    city VARCHAR(100),
    contact_number VARCHAR(50),
    operating_hours VARCHAR(255),
    open_24x7 BOOLEAN NOT NULL DEFAULT FALSE,
    hospital_id BIGINT REFERENCES hospitals(id),
    verified BOOLEAN NOT NULL DEFAULT FALSE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

-- Reported unit counts only. No reservation or compatibility decision is made.
CREATE TABLE blood_bank_inventory (
    blood_bank_id BIGINT NOT NULL REFERENCES blood_banks(id),
    blood_group VARCHAR(3) NOT NULL CHECK (blood_group IN ('A+', 'A-', 'B+', 'B-', 'AB+', 'AB-', 'O+', 'O-')),
    units_available INT NOT NULL CHECK (units_available >= 0),
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by_user_id BIGINT REFERENCES users(id),
    PRIMARY KEY (blood_bank_id, blood_group)
);
