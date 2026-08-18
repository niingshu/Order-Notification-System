-- Dev seed. Normally run via scripts\seed-dev.ps1, which wires up psql and credentials.
-- Not a Flyway migration -- flyway_schema_history is shared with the deployed app,
-- so a dev-only migration there leaves a receipt the container cannot resolve.
-- Ids are hardcoded so request bodies stay copy-pasteable between runs.

INSERT INTO users (id, email, password_hash, first_name, last_name) VALUES
    ('11111111-1111-1111-1111-111111111111', 'test@example.com', 'not-a-real-hash', 'Test', 'User')
ON CONFLICT (id) DO NOTHING;

-- Stock level is the point of each row, not the name -- one product per drill.
-- DO UPDATE, not DO NOTHING: re-running resets stock the drills drained, otherwise
-- "always in stock" quietly becomes "out of stock" and the next drill lies to you.
INSERT INTO products (id, name, price, stock) VALUES
    ('22222222-2222-2222-2222-222222222222', 'Mouse',    25.00, 100),  -- always available
    ('33333333-3333-3333-3333-333333333333', 'Keyboard', 80.00,  50),  -- always available
    ('44444444-4444-4444-4444-444444444444', 'Monitor', 200.00,   1),  -- succeeds once, then fails
    ('55555555-5555-5555-5555-555555555555', 'Webcam',   45.00,   0)   -- never succeeds
ON CONFLICT (id) DO UPDATE
    SET name = EXCLUDED.name, price = EXCLUDED.price, stock = EXCLUDED.stock;

-- Clearing drill orders is destructive, so it stays commented. order_items first (FK).
--   DELETE FROM order_items WHERE order_id IN (SELECT id FROM orders WHERE user_id = '11111111-1111-1111-1111-111111111111');
--   DELETE FROM orders WHERE user_id = '11111111-1111-1111-1111-111111111111';
