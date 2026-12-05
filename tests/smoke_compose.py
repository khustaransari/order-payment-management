"""Exercise the packaged app against the Compose PostgreSQL and Kafka services."""

import json
import subprocess
import sys
import time
from urllib.error import URLError
from urllib.request import Request, urlopen
from uuid import uuid4


def http(base_url, path, payload=None, key=None):
    headers = {}
    data = None
    if payload is not None:
        data = json.dumps(payload).encode()
        headers = {"Content-Type": "application/json", "Idempotency-Key": key}
    with urlopen(Request(base_url + path, data=data, headers=headers), timeout=5) as response:
        return json.load(response)


def wait_until(check, description):
    deadline = time.monotonic() + 90
    last_error = None
    while time.monotonic() < deadline:
        try:
            if check():
                return
        except (URLError, TimeoutError, ConnectionError) as error:
            last_error = error
        time.sleep(1)
    raise AssertionError(f"Timed out waiting for {description}") from last_error


def main(base_url):
    wait_until(lambda: http(base_url, "/actuator/health")["status"] == "UP", "API health")
    sku = f"smoke-{uuid4()}"
    subprocess.run(
        ["docker", "compose", "exec", "-T", "postgres", "sh", "-c",
         'exec psql -X -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"'],
        input=f"INSERT INTO inventory VALUES ('{sku}', 1);\n",
        text=True, check=True, timeout=15,
    )

    def expect_outcome(approved, expected):
        order_id = str(uuid4())
        payload = {"sku": sku, "quantity": 1, "mockPaymentApproved": approved}

        def reached_outcome():
            order = http(base_url, "/orders/async", payload, order_id)
            if order["orderId"] != order_id or order["status"] not in ("PENDING", expected):
                raise AssertionError(f"Unexpected order response: {order}")
            return order["status"] == expected

        wait_until(reached_outcome, expected)

    expect_outcome(False, "PAYMENT_DECLINED")
    expect_outcome(True, "CONFIRMED")
    expect_outcome(True, "OUT_OF_STOCK")
    print("PASS: Kafka decline restored one unit, approval consumed it, next order was rejected")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "http://127.0.0.1:8080")
