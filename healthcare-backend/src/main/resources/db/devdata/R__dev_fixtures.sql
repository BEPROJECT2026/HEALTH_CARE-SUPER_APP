-- DEVELOPMENT FIXTURES ONLY. Loaded when SPRING_PROFILES_ACTIVE includes "dev"
-- (FLYWAY location classpath:db/devdata). Every name says "(Sample)" so fixture data
-- is never mistaken for a real facility, price, stock level or bed count.
-- Idempotent: safe to re-run when this file changes.

INSERT INTO hospitals (name, registration_number, address, city, state, phone, verified, active, specializations,
                       emergency_phone, has_emergency, has_icu, created_at, updated_at)
SELECT 'Central Metro Hospital (Sample)', 'DEV-HOSP-001', '12 Sample Road', 'Pune', 'Maharashtra', '+91 20 0000 0001',
       TRUE, TRUE, E'Cardiology\nGeneral Medicine\nPediatrics', '+91 20 0000 0911', TRUE, TRUE, now(), now()
WHERE NOT EXISTS (SELECT 1 FROM hospitals WHERE registration_number = 'DEV-HOSP-001');

INSERT INTO hospitals (name, registration_number, address, city, state, phone, verified, active, specializations,
                       has_emergency, has_icu, created_at, updated_at)
SELECT 'Riverside Clinic (Sample)', 'DEV-HOSP-002', '48 Example Lane', 'Pune', 'Maharashtra', '+91 20 0000 0002',
       TRUE, TRUE, E'Dermatology\nOrthopedics', FALSE, FALSE, now(), now()
WHERE NOT EXISTS (SELECT 1 FROM hospitals WHERE registration_number = 'DEV-HOSP-002');

INSERT INTO hospital_bed_inventory (hospital_id, bed_type, total_beds, available_beds, updated_at)
SELECT h.id, t.bed_type, t.total, t.available, now()
FROM hospitals h
CROSS JOIN (VALUES ('ICU', 10, 2), ('GENERAL', 80, 14), ('EMERGENCY', 12, 3)) AS t(bed_type, total, available)
WHERE h.registration_number = 'DEV-HOSP-001'
ON CONFLICT (hospital_id, bed_type) DO NOTHING;

INSERT INTO diagnostic_centers (name, address, city, contact_number, accreditation, opening_hours, collection_times,
                                slot_capacity, home_collection_enabled, verified, active, created_at, updated_at)
SELECT 'Precision Diagnostics (Sample)', '7 Sample Plaza', 'Pune', '+91 20 0000 0100', 'Sample accreditation',
       'Mon-Sat 07:00-19:00', '09:00 AM,11:00 AM,02:00 PM,04:00 PM', 4, TRUE, TRUE, TRUE, now(), now()
WHERE NOT EXISTS (SELECT 1 FROM diagnostic_centers WHERE name = 'Precision Diagnostics (Sample)');

INSERT INTO diagnostic_tests (code, name, category, description, turnaround_time, preparation_notes, fasting_required,
                              fasting_hours, parameters_count, home_collection_available, active, created_at, updated_at)
VALUES ('DEV-CBC', 'Complete Blood Count (Sample)', 'Hematology', 'Sample catalog entry', '24 hours', 'No preparation needed',
        FALSE, NULL, 20, TRUE, TRUE, now(), now()),
       ('DEV-LIPID', 'Lipid Profile (Sample)', 'Cardiology', 'Sample catalog entry', '24 hours', 'Fast for 10-12 hours',
        TRUE, 12, 8, TRUE, TRUE, now(), now()),
       ('DEV-MRI', 'MRI Brain (Sample)', 'Radiology', 'Sample catalog entry; center visit only', '48 hours',
        'Remove metal objects', FALSE, NULL, NULL, FALSE, TRUE, now(), now())
ON CONFLICT (code) DO NOTHING;

INSERT INTO diagnostic_center_tests (center_id, test_id, price, discounted_price, currency, home_collection_available, active)
SELECT c.id, t.id, p.price, p.discounted, 'INR', p.home, TRUE
FROM diagnostic_centers c
JOIN (VALUES ('DEV-CBC', 450.00, 399.00, TRUE), ('DEV-LIPID', 900.00, NULL, TRUE), ('DEV-MRI', 6500.00, NULL, FALSE))
    AS p(code, price, discounted, home) ON TRUE
JOIN diagnostic_tests t ON t.code = p.code
WHERE c.name = 'Precision Diagnostics (Sample)'
ON CONFLICT (center_id, test_id) DO NOTHING;

INSERT INTO pharmacies (name, address, city, phone, license_number, verified, active, created_at, updated_at)
SELECT 'Neighbourhood Pharmacy (Sample)', '3 Sample Market', 'Pune', '+91 20 0000 0200', 'DEV-PHARM-001', TRUE, TRUE, now(), now()
WHERE NOT EXISTS (SELECT 1 FROM pharmacies WHERE license_number = 'DEV-PHARM-001');

INSERT INTO medicines (pharmacy_id, name, generic_name, manufacturer, category, price, discount_price, currency, dosage_form,
                       strength, stock_quantity, requires_prescription, description, created_at, updated_at)
SELECT p.id, m.name, m.generic, 'Sample Pharma', m.category, m.price, m.discount, 'INR', m.form, m.strength, m.stock, m.rx,
       'Sample catalog entry', now(), now()
FROM pharmacies p
CROSS JOIN (VALUES
    ('Paracetamol (Sample)', 'Paracetamol', 'ANALGESIC', 25.00, NULL::numeric, 'Tablet', '500mg', 200, FALSE),
    ('Amoxicillin (Sample)', 'Amoxicillin', 'ANTIBIOTIC', 120.00, 99.00, 'Capsule', '500mg', 60, TRUE),
    ('Vitamin D3 (Sample)', 'Cholecalciferol', 'VITAMINS', 180.00, NULL::numeric, 'Capsule', '1000 IU', 0, FALSE)
) AS m(name, generic, category, price, discount, form, strength, stock, rx)
WHERE p.license_number = 'DEV-PHARM-001'
  AND NOT EXISTS (SELECT 1 FROM medicines x WHERE x.pharmacy_id = p.id AND x.name = m.name);

INSERT INTO blood_banks (name, address, city, contact_number, operating_hours, open_24x7, verified, active, created_at, updated_at)
SELECT 'City Blood Centre (Sample)', '9 Sample Avenue', 'Pune', '+91 20 0000 0300', '24 hours', TRUE, TRUE, TRUE, now(), now()
WHERE NOT EXISTS (SELECT 1 FROM blood_banks WHERE name = 'City Blood Centre (Sample)');

INSERT INTO blood_bank_inventory (blood_bank_id, blood_group, units_available, updated_at)
SELECT b.id, g.grp, g.units, now()
FROM blood_banks b
CROSS JOIN (VALUES ('A+', 20), ('A-', 3), ('B+', 12), ('O+', 25), ('O-', 0), ('AB+', 6)) AS g(grp, units)
WHERE b.name = 'City Blood Centre (Sample)'
ON CONFLICT (blood_bank_id, blood_group) DO NOTHING;
