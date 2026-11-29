"""Run against a dedicated test database with db/001_inventory.sql applied."""
import subprocess
import unittest
from concurrent.futures import ThreadPoolExecutor
from threading import Barrier
from uuid import uuid4


def query(sql, *, expect_error=False):
    result = subprocess.run(
        ["psql", "-XAtq", "-v", "ON_ERROR_STOP=1", "-c", sql],
        capture_output=True, text=True, timeout=20, check=False,
    )
    if expect_error:
        if result.returncode == 0:
            raise AssertionError("Expected PostgreSQL to reject the request")
        return result.stderr
    result.check_returncode()
    return result.stdout.strip()


def reserve(key, quantity=1, *, expect_error=False):
    return query(
        f"SELECT reserve_inventory('{key}', 'last-unit', {quantity})",
        expect_error=expect_error,
    )


def race(first, second):
    start = Barrier(2, timeout=5)

    def attempt(key):
        start.wait()
        return reserve(key)

    with ThreadPoolExecutor(max_workers=2) as pool:
        results = [pool.submit(attempt, key) for key in (first, second)]
        return [result.result(timeout=25) for result in results]


class InventoryTest(unittest.TestCase):
    def setUp(self):
        query("""
            TRUNCATE inventory_reservation, inventory;
            INSERT INTO inventory VALUES ('last-unit', 1);
        """)

    def test_different_orders_compete_for_last_unit(self):
        first, second = uuid4(), uuid4()
        outcomes = race(first, second)
        self.assertCountEqual(outcomes, ["t", "f"])
        self.assertEqual(query("SELECT available FROM inventory"), "0")
        self.assertEqual(query("SELECT count(*) FROM inventory_reservation"), "2")
        self.assertEqual(reserve(first), outcomes[0])
        self.assertEqual(reserve(second), outcomes[1])

    def test_simultaneous_retries_deduct_once(self):
        key = uuid4()
        self.assertEqual(race(key, key), ["t", "t"])
        self.assertEqual(query("SELECT available FROM inventory"), "0")
        self.assertEqual(query("SELECT count(*) FROM inventory_reservation"), "1")

    def test_reusing_key_with_different_quantity_fails(self):
        key = uuid4()
        self.assertEqual(reserve(key, 2), "f")
        error = reserve(key, expect_error=True)
        self.assertIn("different inputs", error)
        self.assertEqual(query("SELECT available FROM inventory"), "1")

    def test_rollback_reverts_stock_and_receipt(self):
        key = uuid4()
        query(f"BEGIN; SELECT reserve_inventory('{key}', 'last-unit', 1); ROLLBACK;")
        self.assertEqual(query("SELECT available FROM inventory"), "1")
        self.assertEqual(query("SELECT count(*) FROM inventory_reservation"), "0")
        self.assertEqual(reserve(key), "t")

    def test_invalid_quantity_leaves_state_unchanged(self):
        self.assertIn("check constraint", reserve(uuid4(), 0, expect_error=True))
        self.assertEqual(query("SELECT available FROM inventory"), "1")
        self.assertEqual(query("SELECT count(*) FROM inventory_reservation"), "0")


if __name__ == "__main__":
    unittest.main(verbosity=2)
