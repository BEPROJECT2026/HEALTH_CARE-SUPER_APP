CREATE TABLE diagnostic_centers (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    address TEXT NOT NULL,
    city VARCHAR(100),
    contact_number VARCHAR(50),
    accreditation VARCHAR(255),
    opening_hours VARCHAR(255),
    collection_times TEXT NOT NULL,
    slot_capacity INT NOT NULL DEFAULT 4 CHECK (slot_capacity BETWEEN 1 AND 500),
    home_collection_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    verified BOOLEAN NOT NULL DEFAULT FALSE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE diagnostic_tests (
    id BIGSERIAL PRIMARY KEY,
    code VARCHAR(50) NOT NULL UNIQUE,
    name VARCHAR(255) NOT NULL,
    category VARCHAR(100) NOT NULL,
    description TEXT,
    turnaround_time VARCHAR(100),
    preparation_notes TEXT,
    fasting_required BOOLEAN NOT NULL DEFAULT FALSE,
    fasting_hours INT CHECK (fasting_hours IS NULL OR fasting_hours BETWEEN 0 AND 48),
    parameters_count INT,
    home_collection_available BOOLEAN NOT NULL DEFAULT FALSE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_diagnostic_tests_category ON diagnostic_tests(category);

-- Which center offers which test, at which price.
CREATE TABLE diagnostic_center_tests (
    center_id BIGINT NOT NULL REFERENCES diagnostic_centers(id),
    test_id BIGINT NOT NULL REFERENCES diagnostic_tests(id),
    price NUMERIC(10, 2) NOT NULL CHECK (price >= 0),
    discounted_price NUMERIC(10, 2) CHECK (discounted_price IS NULL OR discounted_price >= 0),
    currency VARCHAR(3) NOT NULL,
    home_collection_available BOOLEAN NOT NULL DEFAULT FALSE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    PRIMARY KEY (center_id, test_id)
);

CREATE TABLE diagnostic_bookings (
    id BIGSERIAL PRIMARY KEY,
    booking_ref VARCHAR(30) NOT NULL UNIQUE,
    patient_id BIGINT NOT NULL REFERENCES patients(id),
    center_id BIGINT NOT NULL REFERENCES diagnostic_centers(id),
    test_id BIGINT NOT NULL REFERENCES diagnostic_tests(id),
    collection_type VARCHAR(20) NOT NULL CHECK (collection_type IN ('HOME_COLLECTION', 'CENTER_VISIT')),
    scheduled_date DATE NOT NULL,
    scheduled_time TIME NOT NULL,
    patient_address TEXT,
    status VARCHAR(30) NOT NULL
        CHECK (status IN ('BOOKED', 'SAMPLE_COLLECTION', 'PROCESSING', 'REPORT_READY', 'DELIVERED', 'CANCELLED')),
    price NUMERIC(10, 2) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    cancellation_reason TEXT,
    cancelled_at TIMESTAMPTZ,
    report_record_id BIGINT REFERENCES medical_records(id),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT chk_home_collection_address
        CHECK (collection_type <> 'HOME_COLLECTION' OR patient_address IS NOT NULL)
);
CREATE UNIQUE INDEX ux_diagnostic_bookings_duplicate
    ON diagnostic_bookings(patient_id, center_id, test_id, scheduled_date, scheduled_time)
    WHERE status <> 'CANCELLED';
CREATE INDEX idx_diagnostic_bookings_slot
    ON diagnostic_bookings(center_id, scheduled_date, scheduled_time) WHERE status <> 'CANCELLED';
CREATE INDEX idx_diagnostic_bookings_patient ON diagnostic_bookings(patient_id, created_at DESC);

CREATE TABLE diagnostic_booking_events (
    id BIGSERIAL PRIMARY KEY,
    booking_id BIGINT NOT NULL REFERENCES diagnostic_bookings(id) ON DELETE CASCADE,
    status VARCHAR(30) NOT NULL,
    actor_user_id BIGINT REFERENCES users(id),
    occurred_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE pharmacies (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    address TEXT NOT NULL,
    city VARCHAR(100),
    phone VARCHAR(50),
    license_number VARCHAR(100) UNIQUE,
    verified BOOLEAN NOT NULL DEFAULT FALSE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE medicines (
    id BIGSERIAL PRIMARY KEY,
    pharmacy_id BIGINT NOT NULL REFERENCES pharmacies(id),
    name VARCHAR(255) NOT NULL,
    generic_name VARCHAR(255),
    manufacturer VARCHAR(255),
    category VARCHAR(30) NOT NULL
        CHECK (category IN ('ANTIBIOTIC', 'ANALGESIC', 'CARDIOLOGY', 'DIABETES', 'VITAMINS', 'FIRST_AID', 'RESPIRATORY')),
    price NUMERIC(10, 2) NOT NULL CHECK (price >= 0),
    discount_price NUMERIC(10, 2) CHECK (discount_price IS NULL OR discount_price >= 0),
    currency VARCHAR(3) NOT NULL,
    dosage_form VARCHAR(100),
    strength VARCHAR(100),
    stock_quantity INT NOT NULL DEFAULT 0 CHECK (stock_quantity >= 0),
    requires_prescription BOOLEAN NOT NULL DEFAULT FALSE,
    description TEXT,
    side_effects TEXT,
    image_url VARCHAR(1024),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_medicines_category ON medicines(category);
CREATE INDEX idx_medicines_name ON medicines(lower(name));

CREATE TABLE pharmacy_orders (
    id BIGSERIAL PRIMARY KEY,
    order_number VARCHAR(40) NOT NULL UNIQUE,
    patient_id BIGINT NOT NULL REFERENCES patients(id),
    pharmacy_id BIGINT NOT NULL REFERENCES pharmacies(id),
    status VARCHAR(30) NOT NULL
        CHECK (status IN ('CREATED', 'PAYMENT_PENDING', 'CONFIRMED', 'PHARMACY_PROCESSING', 'PACKED',
                          'OUT_FOR_DELIVERY', 'DELIVERED', 'PAYMENT_FAILED', 'CANCELLED', 'REFUNDED')),
    payment_method VARCHAR(30) NOT NULL,
    payment_status VARCHAR(30) NOT NULL
        CHECK (payment_status IN ('DUE_ON_DELIVERY', 'NOT_COLLECTED', 'COLLECTED_ON_DELIVERY')),
    subtotal NUMERIC(12, 2) NOT NULL CHECK (subtotal >= 0),
    discount_amount NUMERIC(12, 2) NOT NULL DEFAULT 0 CHECK (discount_amount >= 0),
    delivery_fee NUMERIC(12, 2) NOT NULL CHECK (delivery_fee >= 0),
    final_amount NUMERIC(12, 2) NOT NULL CHECK (final_amount >= 0),
    currency VARCHAR(3) NOT NULL,
    delivery_address TEXT NOT NULL,
    prescription_record_id BIGINT REFERENCES medical_records(id),
    prescription_review_status VARCHAR(20) NOT NULL
        CHECK (prescription_review_status IN ('NOT_REQUIRED', 'PENDING_REVIEW', 'APPROVED', 'REJECTED')),
    cancellation_reason TEXT,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_pharmacy_orders_patient ON pharmacy_orders(patient_id, created_at DESC);
CREATE INDEX idx_pharmacy_orders_pharmacy ON pharmacy_orders(pharmacy_id, status);

CREATE TABLE pharmacy_order_items (
    id BIGSERIAL PRIMARY KEY,
    order_id BIGINT NOT NULL REFERENCES pharmacy_orders(id) ON DELETE CASCADE,
    medicine_id BIGINT NOT NULL REFERENCES medicines(id),
    medicine_name VARCHAR(255) NOT NULL,
    unit_price NUMERIC(10, 2) NOT NULL CHECK (unit_price >= 0),
    quantity INT NOT NULL CHECK (quantity BETWEEN 1 AND 100),
    line_total NUMERIC(12, 2) NOT NULL CHECK (line_total >= 0),
    requires_prescription BOOLEAN NOT NULL
);
CREATE INDEX idx_pharmacy_order_items_order ON pharmacy_order_items(order_id);

CREATE TABLE pharmacy_order_events (
    id BIGSERIAL PRIMARY KEY,
    order_id BIGINT NOT NULL REFERENCES pharmacy_orders(id) ON DELETE CASCADE,
    status VARCHAR(30) NOT NULL,
    description VARCHAR(500) NOT NULL,
    actor_user_id BIGINT REFERENCES users(id),
    occurred_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_pharmacy_order_events ON pharmacy_order_events(order_id, occurred_at);
