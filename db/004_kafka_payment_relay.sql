BEGIN;

ALTER TABLE payment_outbox ADD COLUMN published_at timestamptz;

CREATE INDEX payment_outbox_unpublished
    ON payment_outbox (enqueued_at, order_id)
    WHERE processed_at IS NULL AND published_at IS NULL;

CREATE FUNCTION finish_mock_payment(next_order_id uuid)
RETURNS boolean
LANGUAGE plpgsql
AS $$
DECLARE
    payment_order orders%ROWTYPE;
BEGIN
    PERFORM 1 FROM payment_outbox
    WHERE order_id = next_order_id AND processed_at IS NULL
    FOR UPDATE;

    IF NOT FOUND THEN
        RETURN false;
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

    RETURN true;
END;
$$;

CREATE OR REPLACE FUNCTION process_mock_payment()
RETURNS uuid
LANGUAGE plpgsql
AS $$
DECLARE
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

    PERFORM finish_mock_payment(next_order_id);
    RETURN next_order_id;
END;
$$;

COMMIT;
