BEGIN;

CREATE TABLE orders (
    order_id uuid PRIMARY KEY,
    sku text NOT NULL CHECK (btrim(sku) <> ''),
    quantity integer NOT NULL CHECK (quantity > 0),
    mock_payment_approved boolean NOT NULL,
    status text NOT NULL CHECK (
        status IN ('PENDING', 'CONFIRMED', 'OUT_OF_STOCK', 'PAYMENT_DECLINED')
    )
);

CREATE FUNCTION place_order(request_id uuid, request_sku text, units integer, approve boolean)
RETURNS text
LANGUAGE plpgsql
AS $$
DECLARE
    previous orders%ROWTYPE;
    outcome text;
BEGIN
    INSERT INTO orders (order_id, sku, quantity, mock_payment_approved, status)
    VALUES (request_id, request_sku, units, approve, 'PENDING')
    ON CONFLICT (order_id) DO NOTHING;

    IF NOT FOUND THEN
        SELECT * INTO STRICT previous FROM orders WHERE order_id = request_id;
        IF (previous.sku, previous.quantity, previous.mock_payment_approved)
                IS DISTINCT FROM (request_sku, units, approve) THEN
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

COMMIT;
