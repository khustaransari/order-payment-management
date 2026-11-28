BEGIN;

CREATE TABLE inventory (
    sku text PRIMARY KEY CHECK (btrim(sku) <> ''),
    available integer NOT NULL CHECK (available >= 0)
);

CREATE TABLE inventory_reservation (
    reservation_id uuid PRIMARY KEY,
    sku text NOT NULL CHECK (btrim(sku) <> ''),
    quantity integer NOT NULL CHECK (quantity > 0),
    accepted boolean NOT NULL
);

CREATE FUNCTION reserve_inventory(request_id uuid, request_sku text, units integer)
RETURNS boolean
LANGUAGE plpgsql
AS $$
DECLARE
    previous inventory_reservation%ROWTYPE;
    reserved boolean;
BEGIN
    INSERT INTO inventory_reservation (reservation_id, sku, quantity, accepted)
    VALUES (request_id, request_sku, units, false)
    ON CONFLICT (reservation_id) DO NOTHING;

    IF NOT FOUND THEN
        SELECT * INTO STRICT previous
        FROM inventory_reservation
        WHERE reservation_id = request_id;

        IF previous.sku <> request_sku OR previous.quantity <> units THEN
            RAISE EXCEPTION 'Reservation ID already used with different inputs'
                USING ERRCODE = '22023';
        END IF;
        RETURN previous.accepted;
    END IF;

    UPDATE inventory
    SET available = available - units
    WHERE sku = request_sku AND available >= units;
    reserved := FOUND;

    UPDATE inventory_reservation
    SET accepted = reserved
    WHERE reservation_id = request_id;

    RETURN reserved;
END;
$$;

COMMIT;
