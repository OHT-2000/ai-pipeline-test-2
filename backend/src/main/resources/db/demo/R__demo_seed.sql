-- Demo data for the local PoC (docker compose up).
--
-- Every demo account uses the same password: DemoPass!2026
-- The hash below is Argon2id with the application's configured parameters.
--
-- This repeatable Flyway migration is only loaded when the backend runs with
-- SPRING_FLYWAY_LOCATIONS=classpath:db/migration,classpath:db/demo. Tests and
-- production-style runs keep the default location and never see this data.
--
-- IDs are deterministic so the script can run again without duplicating rows.
-- Immutable history tables use ON CONFLICT DO NOTHING.

INSERT INTO app_user (id, email, password_hash, display_name, phone_e164, city,
    contact_sharing_enabled, contact_sharing_updated_at, status, email_verified_at,
    last_login_at, created_at, updated_at)
VALUES
    ('a0000000-0000-4000-8000-000000000001', 'admin@demo.marketplace',
     '$argon2id$v=19$m=65536,t=3,p=4$dCCSn9mnf0K04AtirhwHig$aa3BYLZdxjEmeypKAkh3BTBZ/xiaWwWzU47GSFc656k',
     'Avery Admin', '+491700000001', 'Berlin', false, NULL, 'ACTIVE',
     now() - interval '120 days', now() - interval '2 hours', now() - interval '120 days',
     now() - interval '2 hours'),
    ('a0000000-0000-4000-8000-000000000002', 'moderator@demo.marketplace',
     '$argon2id$v=19$m=65536,t=3,p=4$dCCSn9mnf0K04AtirhwHig$aa3BYLZdxjEmeypKAkh3BTBZ/xiaWwWzU47GSFc656k',
     'Morgan Moderator', '+491700000002', 'Hamburg', false, NULL, 'ACTIVE',
     now() - interval '110 days', now() - interval '1 day', now() - interval '110 days',
     now() - interval '1 day'),
    ('a0000000-0000-4000-8000-000000000003', 'mara.seller@demo.marketplace',
     '$argon2id$v=19$m=65536,t=3,p=4$dCCSn9mnf0K04AtirhwHig$aa3BYLZdxjEmeypKAkh3BTBZ/xiaWwWzU47GSFc656k',
     'Mara Klein', '+491700000003', 'Berlin', true, now() - interval '30 days', 'ACTIVE',
     now() - interval '100 days', now() - interval '3 hours', now() - interval '100 days',
     now() - interval '3 hours'),
    ('a0000000-0000-4000-8000-000000000004', 'jonas.seller@demo.marketplace',
     '$argon2id$v=19$m=65536,t=3,p=4$dCCSn9mnf0K04AtirhwHig$aa3BYLZdxjEmeypKAkh3BTBZ/xiaWwWzU47GSFc656k',
     'Jonas Weber', '+491700000004', 'Munich', true, now() - interval '20 days', 'ACTIVE',
     now() - interval '95 days', now() - interval '5 hours', now() - interval '95 days',
     now() - interval '5 hours'),
    ('a0000000-0000-4000-8000-000000000005', 'lea.buyer@demo.marketplace',
     '$argon2id$v=19$m=65536,t=3,p=4$dCCSn9mnf0K04AtirhwHig$aa3BYLZdxjEmeypKAkh3BTBZ/xiaWwWzU47GSFc656k',
     'Lea Hoffmann', '+491700000005', 'Cologne', false, NULL, 'ACTIVE',
     now() - interval '80 days', now() - interval '1 hour', now() - interval '80 days',
     now() - interval '1 hour'),
    ('a0000000-0000-4000-8000-000000000006', 'timo.buyer@demo.marketplace',
     '$argon2id$v=19$m=65536,t=3,p=4$dCCSn9mnf0K04AtirhwHig$aa3BYLZdxjEmeypKAkh3BTBZ/xiaWwWzU47GSFc656k',
     'Timo Schmitt', '+491700000006', 'Leipzig', false, NULL, 'ACTIVE',
     now() - interval '70 days', now() - interval '6 hours', now() - interval '70 days',
     now() - interval '6 hours')
ON CONFLICT (id) DO NOTHING;

INSERT INTO user_role (user_id, role, granted_by, granted_at) VALUES
    ('a0000000-0000-4000-8000-000000000001', 'ADMIN', NULL, now() - interval '120 days'),
    ('a0000000-0000-4000-8000-000000000001', 'SELLER', NULL, now() - interval '120 days'),
    ('a0000000-0000-4000-8000-000000000002', 'MODERATOR', 'a0000000-0000-4000-8000-000000000001',
     now() - interval '90 days'),
    ('a0000000-0000-4000-8000-000000000002', 'SELLER', 'a0000000-0000-4000-8000-000000000001',
     now() - interval '90 days'),
    ('a0000000-0000-4000-8000-000000000003', 'SELLER', 'a0000000-0000-4000-8000-000000000001',
     now() - interval '100 days'),
    ('a0000000-0000-4000-8000-000000000004', 'SELLER', 'a0000000-0000-4000-8000-000000000001',
     now() - interval '95 days'),
    ('a0000000-0000-4000-8000-000000000005', 'SELLER', 'a0000000-0000-4000-8000-000000000001',
     now() - interval '80 days'),
    ('a0000000-0000-4000-8000-000000000006', 'SELLER', 'a0000000-0000-4000-8000-000000000001',
     now() - interval '70 days')
ON CONFLICT DO NOTHING;

INSERT INTO consent_record (id, user_id, consent_type, document_version, granted_at, source) VALUES
    ('c0000000-0000-4000-8000-000000000001', 'a0000000-0000-4000-8000-000000000003',
     'TERMS', '2026-01', now() - interval '100 days', 'WEB'),
    ('c0000000-0000-4000-8000-000000000002', 'a0000000-0000-4000-8000-000000000003',
     'PRIVACY', '2026-01', now() - interval '100 days', 'WEB'),
    ('c0000000-0000-4000-8000-000000000003', 'a0000000-0000-4000-8000-000000000003',
     'CONTACT_SHARING', '2026-01', now() - interval '30 days', 'WEB'),
    ('c0000000-0000-4000-8000-000000000004', 'a0000000-0000-4000-8000-000000000004',
     'TERMS', '2026-01', now() - interval '95 days', 'WEB'),
    ('c0000000-0000-4000-8000-000000000005', 'a0000000-0000-4000-8000-000000000004',
     'PRIVACY', '2026-01', now() - interval '95 days', 'WEB'),
    ('c0000000-0000-4000-8000-000000000006', 'a0000000-0000-4000-8000-000000000004',
     'CONTACT_SHARING', '2026-01', now() - interval '20 days', 'WEB'),
    ('c0000000-0000-4000-8000-000000000007', 'a0000000-0000-4000-8000-000000000005',
     'TERMS', '2026-01', now() - interval '80 days', 'WEB'),
    ('c0000000-0000-4000-8000-000000000008', 'a0000000-0000-4000-8000-000000000005',
     'PRIVACY', '2026-01', now() - interval '80 days', 'WEB'),
    ('c0000000-0000-4000-8000-000000000009', 'a0000000-0000-4000-8000-000000000005',
     'MARKETING', '2026-01', now() - interval '40 days', 'WEB'),
    ('c0000000-0000-4000-8000-000000000010', 'a0000000-0000-4000-8000-000000000006',
     'TERMS', '2026-01', now() - interval '70 days', 'WEB'),
    ('c0000000-0000-4000-8000-000000000011', 'a0000000-0000-4000-8000-000000000006',
     'PRIVACY', '2026-01', now() - interval '70 days', 'WEB')
ON CONFLICT (id) DO NOTHING;

INSERT INTO listing (id, seller_id, category_id, title, description, condition, sale_mode,
    status, price_minor, suspended_reason_code, published_at, sold_at, created_at, updated_at)
VALUES
    ('b0000000-0000-4000-8000-000000000001', 'a0000000-0000-4000-8000-000000000003',
     (SELECT id FROM category WHERE slug = 'electronics'),
     'Sony WH-1000XM4 headphones',
     'Noise-cancelling over-ear headphones with case, charger and original packaging. Battery still lasts a full day.',
     'LIKE_NEW', 'FIXED_PRICE', 'ACTIVE', 18900, NULL, now() - interval '3 days', NULL,
     now() - interval '3 days', now() - interval '3 days'),
    ('b0000000-0000-4000-8000-000000000002', 'a0000000-0000-4000-8000-000000000004',
     (SELECT id FROM category WHERE slug = 'home-garden'),
     'Mid-century walnut sideboard',
     'Restored 1960s walnut sideboard with two sliding doors and three drawers. Small patina on the top.',
     'GOOD', 'FIXED_PRICE', 'ACTIVE', 42000, NULL, now() - interval '2 days', NULL,
     now() - interval '2 days', now() - interval '2 days'),
    ('b0000000-0000-4000-8000-000000000003', 'a0000000-0000-4000-8000-000000000003',
     (SELECT id FROM category WHERE slug = 'collectibles'),
     'Nintendo Game Boy Color bundle',
     'Working teal Game Boy Color with three games, a link cable and a clear protective shell.',
     'GOOD', 'AUCTION', 'ACTIVE', NULL, NULL, now() - interval '2 days', NULL,
     now() - interval '2 days', now() - interval '2 days'),
    ('b0000000-0000-4000-8000-000000000004', 'a0000000-0000-4000-8000-000000000004',
     (SELECT id FROM category WHERE slug = 'electronics'),
     'Canon AE-1 film camera',
     'Serviced Canon AE-1 with 50mm lens, strap and two rolls of black-and-white film. Auction starts next week.',
     'GOOD', 'AUCTION', 'ACTIVE', NULL, NULL, now() - interval '1 day', NULL,
     now() - interval '1 day', now() - interval '1 day'),
    ('b0000000-0000-4000-8000-000000000005', 'a0000000-0000-4000-8000-000000000004',
     (SELECT id FROM category WHERE slug = 'home-garden'),
     'Brass desk lamp with linen shade',
     'Warm brass desk lamp with a new linen shade and a dimmable LED bulb. Sold, payment is still pending.',
     'GOOD', 'FIXED_PRICE', 'SOLD', 4500, NULL, now() - interval '8 days', now() - interval '2 hours',
     now() - interval '8 days', now() - interval '2 hours'),
    ('b0000000-0000-4000-8000-000000000006', 'a0000000-0000-4000-8000-000000000003',
     (SELECT id FROM category WHERE slug = 'electronics'),
     'Keychron K2 mechanical keyboard',
     'Compact wireless mechanical keyboard with brown switches, PBT keycaps and a wrist rest.',
     'LIKE_NEW', 'FIXED_PRICE', 'SOLD', 8500, NULL, now() - interval '15 days',
     now() - interval '10 days', now() - interval '15 days', now() - interval '9 days'),
    ('b0000000-0000-4000-8000-000000000007', 'a0000000-0000-4000-8000-000000000003',
     (SELECT id FROM category WHERE slug = 'fashion'),
     'Vegetable-tanned leather backpack',
     'Handmade leather backpack with a padded laptop sleeve and brass hardware. Light wear on the base.',
     'GOOD', 'FIXED_PRICE', 'SOLD', 12900, NULL, now() - interval '6 days',
     now() - interval '1 day', now() - interval '6 days', now() - interval '1 day'),
    ('b0000000-0000-4000-8000-000000000008', 'a0000000-0000-4000-8000-000000000004',
     (SELECT id FROM category WHERE slug = 'fashion'),
     'Designer sunglasses replica',
     'Unbranded replica sunglasses sold with a designer label. Listing suspended after a buyer report.',
     'FAIR', 'FIXED_PRICE', 'SUSPENDED', 5900, 'MISLEADING', now() - interval '4 days', NULL,
     now() - interval '4 days', now() - interval '5 hours'),
    ('b0000000-0000-4000-8000-000000000009', 'a0000000-0000-4000-8000-000000000003',
     (SELECT id FROM category WHERE slug = 'fashion'),
     'Winter wool coat',
     'Navy wool coat with a removable hood. Draft listing waiting for measurements and photos.',
     'GOOD', 'FIXED_PRICE', 'DRAFT', 7900, NULL, NULL, NULL,
     now() - interval '1 day', now() - interval '1 day'),
    ('b0000000-0000-4000-8000-000000000010', 'a0000000-0000-4000-8000-000000000004',
     (SELECT id FROM category WHERE slug = 'electronics'),
     'Roland Juno-106 synthesizer',
     'Classic six-voice analog synthesizer, recently serviced with new voice chips and a power supply.',
     'GOOD', 'AUCTION', 'SOLD', NULL, NULL, now() - interval '14 days', now() - interval '5 days',
     now() - interval '14 days', now() - interval '4 days'),
    ('b0000000-0000-4000-8000-000000000011', 'a0000000-0000-4000-8000-000000000003',
     (SELECT id FROM category WHERE slug = 'home-garden'),
     'Hand-thrown ceramic plant pot set',
     'Set of three stoneware plant pots in a matte sand glaze. Drainage holes and matching saucers included.',
     'NEW', 'FIXED_PRICE', 'ACTIVE', 3200, NULL, now() - interval '12 hours', NULL,
     now() - interval '12 hours', now() - interval '12 hours')
ON CONFLICT (id) DO NOTHING;

INSERT INTO auction (listing_id, start_price_minor, reserve_price_minor, buy_now_price_minor,
    min_increment_minor, starts_at, ends_at, status, bid_count, final_price_minor, created_at, updated_at)
VALUES
    ('b0000000-0000-4000-8000-000000000003', 4500, 6000, 12000, 500,
     now() - interval '2 days', now() + interval '14 days', 'OPEN', 2, NULL,
     now() - interval '2 days', now() - interval '20 hours'),
    ('b0000000-0000-4000-8000-000000000004', 12000, 15000, NULL, 1000,
     now() + interval '2 days', now() + interval '9 days', 'SCHEDULED', 0, NULL,
     now() - interval '1 day', now() - interval '1 day'),
    ('b0000000-0000-4000-8000-000000000010', 20000, 25000, 45000, 1000,
     now() - interval '12 days', now() - interval '5 days', 'CLOSED_SOLD', 2, 31000,
     now() - interval '12 days', now() - interval '5 days')
ON CONFLICT (listing_id) DO NOTHING;

INSERT INTO bid (id, listing_id, bidder_id, amount_minor, status, placed_at) VALUES
    ('c1000000-0000-4000-8000-000000000001', 'b0000000-0000-4000-8000-000000000003',
     'a0000000-0000-4000-8000-000000000005', 6500, 'ACTIVE', now() - interval '20 hours'),
    ('c1000000-0000-4000-8000-000000000002', 'b0000000-0000-4000-8000-000000000003',
     'a0000000-0000-4000-8000-000000000006', 6000, 'OUTBID', now() - interval '30 hours'),
    ('c1000000-0000-4000-8000-000000000003', 'b0000000-0000-4000-8000-000000000010',
     'a0000000-0000-4000-8000-000000000005', 31000, 'WON', now() - interval '6 days'),
    ('c1000000-0000-4000-8000-000000000004', 'b0000000-0000-4000-8000-000000000010',
     'a0000000-0000-4000-8000-000000000006', 30000, 'OUTBID', now() - interval '7 days')
ON CONFLICT (id) DO NOTHING;

UPDATE auction SET current_high_bid_id = 'c1000000-0000-4000-8000-000000000001'
WHERE listing_id = 'b0000000-0000-4000-8000-000000000003' AND current_high_bid_id IS NULL;
UPDATE auction SET current_high_bid_id = 'c1000000-0000-4000-8000-000000000003'
WHERE listing_id = 'b0000000-0000-4000-8000-000000000010' AND current_high_bid_id IS NULL;

INSERT INTO marketplace_order (id, listing_id, buyer_id, seller_id, origin, sale_mode,
    item_price_minor, fee_minor, total_minor, status, payment_due_at, paid_at, completed_at,
    created_at, updated_at)
VALUES
    ('d0000000-0000-4000-8000-000000000001', 'b0000000-0000-4000-8000-000000000006',
     'a0000000-0000-4000-8000-000000000005', 'a0000000-0000-4000-8000-000000000003',
     'BUY_NOW', 'FIXED_PRICE', 8500, 340, 8840, 'COMPLETED',
     now() - interval '10 days', now() - interval '10 days', now() - interval '9 days',
     now() - interval '10 days', now() - interval '9 days'),
    ('d0000000-0000-4000-8000-000000000002', 'b0000000-0000-4000-8000-000000000007',
     'a0000000-0000-4000-8000-000000000006', 'a0000000-0000-4000-8000-000000000003',
     'BUY_NOW', 'FIXED_PRICE', 12900, 516, 13416, 'PAID',
     now() - interval '1 day', now() - interval '1 day', NULL,
     now() - interval '1 day', now() - interval '1 day'),
    ('d0000000-0000-4000-8000-000000000003', 'b0000000-0000-4000-8000-000000000005',
     'a0000000-0000-4000-8000-000000000006', 'a0000000-0000-4000-8000-000000000004',
     'BUY_NOW', 'FIXED_PRICE', 4500, 180, 4680, 'AWAITING_PAYMENT',
     now() + interval '1 day', NULL, NULL, now() - interval '2 hours', now() - interval '2 hours'),
    ('d0000000-0000-4000-8000-000000000004', 'b0000000-0000-4000-8000-000000000010',
     'a0000000-0000-4000-8000-000000000005', 'a0000000-0000-4000-8000-000000000004',
     'AUCTION_WIN', 'AUCTION', 31000, 1240, 32240, 'COMPLETED',
     now() - interval '5 days', now() - interval '5 days', now() - interval '4 days',
     now() - interval '5 days', now() - interval '4 days')
ON CONFLICT (id) DO NOTHING;

INSERT INTO payment (id, order_id, provider, provider_ref, amount_minor, status, captured_at, created_at)
VALUES
    ('e0000000-0000-4000-8000-000000000001', 'd0000000-0000-4000-8000-000000000001',
     'SIMULATED', 'demo-payment-001', 8840, 'CAPTURED', now() - interval '10 days',
     now() - interval '10 days'),
    ('e0000000-0000-4000-8000-000000000002', 'd0000000-0000-4000-8000-000000000002',
     'SIMULATED', 'demo-payment-002', 13416, 'CAPTURED', now() - interval '1 day',
     now() - interval '1 day'),
    ('e0000000-0000-4000-8000-000000000003', 'd0000000-0000-4000-8000-000000000004',
     'SIMULATED', 'demo-payment-004', 32240, 'CAPTURED', now() - interval '5 days',
     now() - interval '5 days')
ON CONFLICT (id) DO NOTHING;

INSERT INTO ledger_entry (order_id, account, direction, amount_minor, created_at) VALUES
    ('d0000000-0000-4000-8000-000000000001', 'BUYER', 'DEBIT', 8840, now() - interval '10 days'),
    ('d0000000-0000-4000-8000-000000000001', 'SELLER', 'CREDIT', 8500, now() - interval '10 days'),
    ('d0000000-0000-4000-8000-000000000001', 'PLATFORM', 'CREDIT', 340, now() - interval '10 days'),
    ('d0000000-0000-4000-8000-000000000002', 'BUYER', 'DEBIT', 13416, now() - interval '1 day'),
    ('d0000000-0000-4000-8000-000000000002', 'SELLER', 'CREDIT', 12900, now() - interval '1 day'),
    ('d0000000-0000-4000-8000-000000000002', 'PLATFORM', 'CREDIT', 516, now() - interval '1 day'),
    ('d0000000-0000-4000-8000-000000000004', 'BUYER', 'DEBIT', 32240, now() - interval '5 days'),
    ('d0000000-0000-4000-8000-000000000004', 'SELLER', 'CREDIT', 31000, now() - interval '5 days'),
    ('d0000000-0000-4000-8000-000000000004', 'PLATFORM', 'CREDIT', 1240, now() - interval '5 days')
ON CONFLICT (order_id, account, direction) DO NOTHING;

INSERT INTO order_rating (id, order_id, listing_id, buyer_id, stars, created_at) VALUES
    ('f1000000-0000-4000-8000-000000000001', 'd0000000-0000-4000-8000-000000000001',
     'b0000000-0000-4000-8000-000000000006', 'a0000000-0000-4000-8000-000000000005', 5,
     now() - interval '9 days'),
    ('f1000000-0000-4000-8000-000000000002', 'd0000000-0000-4000-8000-000000000004',
     'b0000000-0000-4000-8000-000000000010', 'a0000000-0000-4000-8000-000000000005', 4,
     now() - interval '4 days')
ON CONFLICT (order_id) DO NOTHING;

INSERT INTO inquiry_thread (id, listing_id, buyer_id, seller_id, status, last_message_at,
    created_at, updated_at)
VALUES
    ('11000000-0000-4000-8000-000000000001', 'b0000000-0000-4000-8000-000000000001',
     'a0000000-0000-4000-8000-000000000005', 'a0000000-0000-4000-8000-000000000003', 'OPEN',
     now() - interval '2 hours', now() - interval '1 day', now() - interval '2 hours'),
    ('11000000-0000-4000-8000-000000000002', 'b0000000-0000-4000-8000-000000000002',
     'a0000000-0000-4000-8000-000000000006', 'a0000000-0000-4000-8000-000000000004', 'OPEN',
     now() - interval '5 hours', now() - interval '2 days', now() - interval '5 hours')
ON CONFLICT (id) DO NOTHING;

INSERT INTO inquiry_message (id, thread_id, sender_id, body, created_at) VALUES
    ('12000000-0000-4000-8000-000000000001', '11000000-0000-4000-8000-000000000001',
     'a0000000-0000-4000-8000-000000000005', 'Hi Mara, do the headphones include the airplane adapter?',
     now() - interval '1 day'),
    ('12000000-0000-4000-8000-000000000002', '11000000-0000-4000-8000-000000000001',
     'a0000000-0000-4000-8000-000000000003', 'Yes, the adapter and the original cable are in the case.',
     now() - interval '20 hours'),
    ('12000000-0000-4000-8000-000000000003', '11000000-0000-4000-8000-000000000001',
     'a0000000-0000-4000-8000-000000000005', 'Great, could you hold them until Friday?',
     now() - interval '2 hours'),
    ('12000000-0000-4000-8000-000000000004', '11000000-0000-4000-8000-000000000002',
     'a0000000-0000-4000-8000-000000000006', 'Is the sideboard solid walnut or veneer?',
     now() - interval '1 day'),
    ('12000000-0000-4000-8000-000000000005', '11000000-0000-4000-8000-000000000002',
     'a0000000-0000-4000-8000-000000000004', 'The doors are solid walnut; the sides are walnut veneer.',
     now() - interval '5 hours')
ON CONFLICT (id) DO NOTHING;

INSERT INTO listing_comment (id, listing_id, author_id, body, created_at) VALUES
    ('13000000-0000-4000-8000-000000000001', 'b0000000-0000-4000-8000-000000000001',
     'a0000000-0000-4000-8000-000000000006', 'Do these work with the PS5 Bluetooth adapter?',
     now() - interval '2 days'),
    ('13000000-0000-4000-8000-000000000002', 'b0000000-0000-4000-8000-000000000001',
     'a0000000-0000-4000-8000-000000000003', 'Yes, they pair fine and the microphone works too.',
     now() - interval '1 day'),
    ('13000000-0000-4000-8000-000000000003', 'b0000000-0000-4000-8000-000000000003',
     'a0000000-0000-4000-8000-000000000005', 'Which three games are included?',
     now() - interval '18 hours'),
    ('13000000-0000-4000-8000-000000000004', 'b0000000-0000-4000-8000-000000000002',
     'a0000000-0000-4000-8000-000000000005', 'Lovely restoration. Is the top oiled or lacquered?',
     now() - interval '12 hours')
ON CONFLICT (id) DO NOTHING;

INSERT INTO report (id, listing_id, reporter_id, reason_code, details, status, created_at,
    resolved_at, resolved_by)
VALUES
    ('14000000-0000-4000-8000-000000000001', 'b0000000-0000-4000-8000-000000000008',
     'a0000000-0000-4000-8000-000000000005', 'MISLEADING',
     'The listing says designer but the item is a replica.', 'OPEN', now() - interval '6 hours',
     NULL, NULL),
    ('14000000-0000-4000-8000-000000000002', 'b0000000-0000-4000-8000-000000000002',
     'a0000000-0000-4000-8000-000000000006', 'SPAM',
     'Reported by mistake while browsing on a phone.', 'DISMISSED', now() - interval '2 days',
     now() - interval '1 day', 'a0000000-0000-4000-8000-000000000002')
ON CONFLICT (id) DO NOTHING;

INSERT INTO moderation_action (id, moderator_id, target_type, target_id, action, reason_code,
    notes, created_at)
VALUES
    ('15000000-0000-4000-8000-000000000001', 'a0000000-0000-4000-8000-000000000002',
     'LISTING', 'b0000000-0000-4000-8000-000000000008', 'HIDE_LISTING', 'MISLEADING',
     'Suspended after the buyer report; seller can appeal with proof of authenticity.',
     now() - interval '5 hours'),
    ('15000000-0000-4000-8000-000000000002', 'a0000000-0000-4000-8000-000000000002',
     'REPORT', '14000000-0000-4000-8000-000000000002', 'RESOLVE_REPORT', 'OTHER',
     'No policy violation found.', now() - interval '1 day')
ON CONFLICT (id) DO NOTHING;

INSERT INTO privacy_request (id, user_id, type, status, requested_at, completed_at, cancelled_at,
    grace_ends_at, archive_path, archive_expires_at, status_updated_at, updated_at)
VALUES
    ('21000000-0000-4000-8000-000000000001', 'a0000000-0000-4000-8000-000000000005',
     'EXPORT', 'COMPLETED', now() - interval '20 days', now() - interval '19 days', NULL, NULL,
     NULL, NULL, now() - interval '19 days', now() - interval '19 days'),
    ('21000000-0000-4000-8000-000000000002', 'a0000000-0000-4000-8000-000000000006',
     'ERASURE', 'CANCELLED', now() - interval '3 days', NULL, now() - interval '2 days',
     now() - interval '1 day', NULL, NULL, now() - interval '2 days', now() - interval '2 days')
ON CONFLICT (id) DO NOTHING;

WITH days AS (
    SELECT i, current_date - i AS stat_date FROM generate_series(0, 6) AS g(i)
), metrics (metric_name, base_value, step_value) AS (
    VALUES
        ('registrations_total', 2, 1),
        ('listings_published_total', 3, 2),
        ('bids_accepted_total', 4, 2),
        ('orders_paid_total', 1, 1),
        ('banner_impressions_total', 80, 20),
        ('banner_clicks_total', 6, 2),
        ('comments_total', 1, 1),
        ('ratings_total', 0, 1),
        ('rating_score_total', 0, 4)
)
INSERT INTO metric_daily (metric_name, stat_date, value, updated_at)
SELECT m.metric_name, d.stat_date, m.base_value + (6 - d.i) * m.step_value, now()
FROM days d CROSS JOIN metrics m
ON CONFLICT (metric_name, stat_date) DO UPDATE
SET value = EXCLUDED.value, updated_at = now();

INSERT INTO audit_log (actor_id, actor_roles, action, target_type, target_id, metadata, created_at)
SELECT 'a0000000-0000-4000-8000-000000000001', 'ADMIN', 'ROLE_GRANTED', 'USER',
       'a0000000-0000-4000-8000-000000000002', '{"role":"MODERATOR","source":"demo-seed"}'::jsonb,
       now() - interval '90 days'
WHERE NOT EXISTS (
    SELECT 1 FROM audit_log
    WHERE action = 'ROLE_GRANTED'
      AND target_id = 'a0000000-0000-4000-8000-000000000002'
      AND metadata->>'source' = 'demo-seed'
);

INSERT INTO audit_log (actor_id, actor_roles, action, target_type, target_id, metadata, created_at)
SELECT 'a0000000-0000-4000-8000-000000000002', 'MODERATOR', 'HIDE_LISTING', 'LISTING',
       'b0000000-0000-4000-8000-000000000008',
       '{"reasonCode":"MISLEADING","source":"demo-seed"}'::jsonb, now() - interval '5 hours'
WHERE NOT EXISTS (
    SELECT 1 FROM audit_log
    WHERE action = 'HIDE_LISTING'
      AND target_id = 'b0000000-0000-4000-8000-000000000008'
      AND metadata->>'source' = 'demo-seed'
);

INSERT INTO audit_log (actor_id, actor_roles, action, target_type, target_id, metadata, created_at)
SELECT 'a0000000-0000-4000-8000-000000000005', 'USER', 'PRIVACY_EXPORT_COMPLETED', 'USER',
       'a0000000-0000-4000-8000-000000000005',
       '{"requestId":"21000000-0000-4000-8000-000000000001","source":"demo-seed"}'::jsonb,
       now() - interval '19 days'
WHERE NOT EXISTS (
    SELECT 1 FROM audit_log
    WHERE action = 'PRIVACY_EXPORT_COMPLETED'
      AND target_id = 'a0000000-0000-4000-8000-000000000005'
      AND metadata->>'source' = 'demo-seed'
);
