-- Synthetic test parcels for M3. The parcels table itself comes from M2's Parcel entity.
-- Synthetic data only.
DELETE FROM audit_logs;
DELETE FROM delivery_proofs;
DELETE FROM delivery_history;
DELETE FROM parcel_assignments;
DELETE FROM parcels;

INSERT INTO parcels (id, seller_id, tracking_number, recipient_name, recipient_phone, recipient_address, weight, current_status)
VALUES (101, 1, 'PT-TEST-0101', 'Test Recipient One', '0120000001', '1 Test Street, Test Town', 1.50, 'REGISTERED'),
       (102, 1, 'PT-TEST-0102', '<script>alert(1)</script>', '0120000002', '<img src=x onerror=alert(2)>', 2.00, 'REGISTERED'),
       (103, 1, 'PT-TEST-0103', 'Test Recipient Three', '0120000003', '3 Test Street, Test Town', 0.75, 'DELIVERED');
