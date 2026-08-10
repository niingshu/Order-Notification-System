-- Dev-only seed data. Run by hand against your dev database; it is NOT a Flyway
-- migration and is not on the application classpath.
--
-- This used to live at db/seed/R__seed_dev_data.sql, layered onto
-- spring.flyway.locations by the dev profile. That wrote a "seed dev data" row
-- into flyway_schema_history, and because the deployed app runs without the
-- seed location, Flyway found a receipt it could not resolve and refused to
-- start. Seed data is per-environment; flyway_schema_history is shared. Keeping
-- them apart is the whole point of this file living here.
--
-- Every statement stays idempotent (ON CONFLICT DO NOTHING) so it is safe to
-- re-run.
--
-- The ids are hardcoded so request bodies stay copy-pasteable between runs
-- instead of having to fish freshly generated UUIDs out of pgAdmin each time.

-- user 1 -> use as "userId" in POST /orders
INSERT INTO users (id, email, password_hash, first_name, last_name) VALUES
    ('11111111-1111-1111-1111-111111111111', 'test@example.com', 'not-a-real-hash', 'Test', 'User')
ON CONFLICT DO NOTHING;

-- products -> use as "productId" in the items array
-- 2 x Mouse + 1 x Keyboard = 130.00, the expected total_amount
INSERT INTO products (id, name, price, stock) VALUES
    ('22222222-2222-2222-2222-222222222222', 'Mouse',    25.00, 10),
    ('33333333-3333-3333-3333-333333333333', 'Keyboard', 80.00,  4)
ON CONFLICT DO NOTHING;
