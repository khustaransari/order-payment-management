BEGIN;

ALTER TABLE orders ADD COLUMN asynchronous_payment boolean NOT NULL DEFAULT false;

CREATE TABLE payment_outbox (
    order_id uuid PRIMARY KEY REFERENCES orders(order_id),
    enqueued_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    processed_at timestamptz
);

CREATE INDEX payment_outbox_pending
    ON payment_outbox (enqueued_at, order_id) WHERE processed_at IS NULL;

CREATE FUNCTION place_order(request_id uuid, request_sku text, units integer, approve boolean,
                            defer_payment boolean)
RETURNS text
LANGUAGE plpgsql
AS $$
DECLARE
    previous orders%ROWTYPE;
    outcome text;
BEGIN
    INSERT INTO orders (order_id, sku, quantity, mock_payment_approved, status, asynchronous_payment)
    VALUES (request_id, request_sku, units, approve, 'PENDING', defer_payment)
    ON CONFLICT (order_id) DO NOTHING;

    IF NOT FOUND THEN
        SELECT * INTO STRICT previous FROM orders WHERE order_id = request_id;
        IF (previous.sku, previous.quantity, previous.mock_payment_approved,
            previous.asynchronous_payment)
                IS DISTINCT FROM (request_sku, units, approve, defer_payment) THEN
            RAISE EXCEPTION 'Order ID already used with different inputs'
                USING ERRCODE = '22023';
        END IF;
        RETURN previous.status;
    END IF;

    UPDATE inventory
    SET available = available - units
    WHERE sku = request_sku AND available >= units;

    IF NOT FOUND THEN
        outcome := 'OUT_OF_STOCK';
    ELSIF defer_payment THEN
        INSERT INTO payment_outbox (order_id) VALUES (request_id);
        RETURN 'PENDING';
    ELSIF approve THEN
        outcome := 'CONFIRMED';
    ELSE
        -- The stock row stays locked until this transaction commits.
        UPDATE inventory SET available = available + units WHERE sku = request_sku;
        outcome := 'PAYMENT_DECLINED';
    END IF;

    UPDATE orders SET status = outcome WHERE order_id = request_id;
    RETURN outcome;
END;
$$;

CREATE OR REPLACE FUNCTION place_order(request_id uuid, request_sku text, units integer,
                                       approve boolean)
RETURNS text
LANGUAGE sql
AS $$
    SELECT place_order(request_id, request_sku, units, approve, false);
$$;

CREATE FUNCTION process_mock_payment()
RETURNS uuid
LANGUAGE plpgsql
AS $$
DECLARE
    payment_order orders%ROWTYPE;
    next_order_id uuid;
BEGIN
    SELECT order_id INTO next_order_id
    FROM payment_outbox
    WHERE processed_at IS NULL
    ORDER BY enqueued_at, order_id
    LIMIT 1
    FOR UPDATE SKIP LOCKED;

    IF NOT FOUND THEN
        RETURN NULL;
    END IF;

    SELECT * INTO STRICT payment_order FROM orders WHERE order_id = next_order_id;
    IF NOT payment_order.mock_payment_approved THEN
        UPDATE inventory SET available = available + payment_order.quantity
        WHERE sku = payment_order.sku;
        IF NOT FOUND THEN
            RAISE EXCEPTION 'Stock row missing for pending order %', next_order_id;
        END IF;
    END IF;

    UPDATE orders
    SET status = CASE WHEN payment_order.mock_payment_approved THEN 'CONFIRMED'
                      ELSE 'PAYMENT_DECLINED' END
    WHERE order_id = next_order_id AND status = 'PENDING';
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Order % is not pending', next_order_id;
    END IF;

    UPDATE payment_outbox SET processed_at = clock_timestamp()
    WHERE order_id = next_order_id;

    RETURN next_order_id;
END;
$$;

COMMIT;
