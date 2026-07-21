-- Dev-only seed data. Loaded ONLY when the "dev" profile is active,
-- because application-dev.properties is what adds classpath:db/seed to
-- spring.flyway.locations. Never runs in a plain (or production) startup.
--
-- R__ = repeatable migration: no version number, always applied after every
-- versioned migration, and re-applied whenever this file's checksum changes.
-- That means it can run more than once, so every statement must be idempotent
-- -- hence ON CONFLICT DO NOTHING on each insert.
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
