ALTER TABLE doctors
    ADD COLUMN bio TEXT,
    ADD COLUMN languages TEXT,
    ADD COLUMN consultation_types VARCHAR(100) NOT NULL DEFAULT 'IN_PERSON',
    ADD COLUMN photo_url VARCHAR(1024),
    ADD COLUMN location VARCHAR(255),
    ADD COLUMN currency VARCHAR(3) NOT NULL DEFAULT 'INR',
    ADD COLUMN slot_duration_minutes INT NOT NULL DEFAULT 30,
    ADD COLUMN accepting_appointments BOOLEAN NOT NULL DEFAULT TRUE;

ALTER TABLE doctors
    ADD CONSTRAINT chk_doctors_slot_duration CHECK (slot_duration_minutes BETWEEN 5 AND 240),
    ADD CONSTRAINT chk_doctors_fee CHECK (consultation_fee IS NULL OR consultation_fee >= 0),
    ADD CONSTRAINT chk_doctors_experience CHECK (experience_years IS NULL OR experience_years >= 0);

CREATE INDEX idx_doctors_specialization ON doctors(lower(specialization));

CREATE TABLE appointments (
    id BIGSERIAL PRIMARY KEY,
    patient_id BIGINT NOT NULL REFERENCES patients(id),
    doctor_id BIGINT NOT NULL REFERENCES doctors(id),
    hospital_id BIGINT REFERENCES hospitals(id),
    slot_date DATE NOT NULL,
    slot_time TIME NOT NULL,
    starts_at TIMESTAMPTZ NOT NULL,
    timezone VARCHAR(64) NOT NULL,
    consultation_type VARCHAR(20) NOT NULL CHECK (consultation_type IN ('IN_PERSON', 'VIDEO', 'AUDIO')),
    consultation_fee NUMERIC(10, 2),
    currency VARCHAR(3) NOT NULL,
    status VARCHAR(20) NOT NULL
        CHECK (status IN ('BOOKED', 'CONFIRMED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED', 'NO_SHOW', 'EXPIRED')),
    reason_for_visit TEXT,
    cancellation_reason TEXT,
    cancelled_by VARCHAR(20),
    consultation_notes TEXT,
    prescription_text TEXT,
    consultation_updated_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0
);

-- A doctor slot can hold one live appointment; cancelled/no-show slots are released.
CREATE UNIQUE INDEX ux_appointments_doctor_slot_active
    ON appointments(doctor_id, slot_date, slot_time)
    WHERE status IN ('BOOKED', 'CONFIRMED', 'IN_PROGRESS');
-- A patient cannot hold two live appointments at the same local time.
CREATE UNIQUE INDEX ux_appointments_patient_slot_active
    ON appointments(patient_id, slot_date, slot_time)
    WHERE status IN ('BOOKED', 'CONFIRMED', 'IN_PROGRESS');
CREATE INDEX idx_appointments_patient ON appointments(patient_id, starts_at DESC);
CREATE INDEX idx_appointments_doctor ON appointments(doctor_id, starts_at);

CREATE TABLE appointment_status_events (
    id BIGSERIAL PRIMARY KEY,
    appointment_id BIGINT NOT NULL REFERENCES appointments(id) ON DELETE CASCADE,
    status VARCHAR(20) NOT NULL,
    actor_user_id BIGINT REFERENCES users(id),
    occurred_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_appointment_events ON appointment_status_events(appointment_id, occurred_at);

CREATE TABLE prescriptions (
    id BIGSERIAL PRIMARY KEY,
    prescription_number VARCHAR(40) NOT NULL UNIQUE,
    patient_id BIGINT NOT NULL REFERENCES patients(id),
    doctor_id BIGINT NOT NULL REFERENCES doctors(id),
    appointment_id BIGINT REFERENCES appointments(id),
    hospital_id BIGINT REFERENCES hospitals(id),
    diagnosis TEXT,
    notes TEXT,
    issued_date DATE NOT NULL,
    valid_until DATE NOT NULL,
    status VARCHAR(20) NOT NULL CHECK (status IN ('ACTIVE', 'COMPLETED', 'EXPIRED', 'CANCELLED')),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT chk_prescription_validity CHECK (valid_until >= issued_date)
);
CREATE INDEX idx_prescriptions_patient ON prescriptions(patient_id, issued_date DESC);
CREATE UNIQUE INDEX ux_prescriptions_appointment ON prescriptions(appointment_id) WHERE appointment_id IS NOT NULL;

CREATE TABLE prescription_items (
    id BIGSERIAL PRIMARY KEY,
    prescription_id BIGINT NOT NULL REFERENCES prescriptions(id) ON DELETE CASCADE,
    medicine_name VARCHAR(255) NOT NULL,
    dosage VARCHAR(255) NOT NULL,
    frequency VARCHAR(255) NOT NULL,
    duration VARCHAR(100) NOT NULL,
    instructions TEXT,
    remaining_refills INT CHECK (remaining_refills IS NULL OR remaining_refills >= 0),
    sort_order INT NOT NULL DEFAULT 0
);
CREATE INDEX idx_prescription_items ON prescription_items(prescription_id);
