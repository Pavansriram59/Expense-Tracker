"""Exercise split accounting through authenticated PostgreSQL HTTP requests."""

import asyncio
import os
from typing import Any

import pytest
from httpx import AsyncClient

from tests.test_accounts import login
from tests.test_transactions import TX, account, balance, draft, post

pytestmark = [
    pytest.mark.asyncio,
    pytest.mark.skipif(os.getenv("TEST_POSTGRES") != "1", reason="Requires PostgreSQL"),
]

SPLITS = "/api/v1/splits"
FRIENDS = "/api/v1/friends"
CASH = "/api/v1/settlements"
DASHBOARD = "/api/v1/analytics/dashboard?month=2026-12"


async def setup_bill(client: AsyncClient) -> tuple[dict[str, str], str, dict[str, Any], str]:
    """Post and split a synthetic INR expense."""
    auth = await login(client, "split-owner")
    bank = await account(client, auth, "Bank", "100")
    payment = await post(client, auth, draft(bank, "EXPENSE", "20.01", category="Food"), "payment")
    assert payment.status_code == 201, payment.text
    friend = (await client.post(FRIENDS, headers=auth, json={"name": "Taylor"})).json()["id"]
    result = await client.post(SPLITS, headers=auth, json={
        "transaction_id": payment.json()["id"], "version": 1,
        "allocation": {"strategy": "EQUAL", "members": [{"friend_id": friend}]},
    })
    assert result.status_code == 201, result.text
    return auth, bank, result.json(), friend


def receipt(bill: dict[str, Any], friend: str, bank: str, amount: str) -> dict[str, str]:
    """Construct a same-currency collection request."""
    return dict(split_id=bill["id"], friend_id=friend, account_id=bank, amount=amount)


async def test_split_receipt_history_and_dashboard(client: AsyncClient) -> None:
    """Personal expense, gross cash, and receivables remain separate."""
    auth, bank, bill, friend = await setup_bill(client)
    assert bill["personal_amount"] == "10.01"
    assert await balance(client, auth, bank) == "79.99"
    partial = receipt(bill, friend, bank, "3")
    first = await post(client, auth, partial, "first", CASH)
    assert first.status_code == 201, first.text
    assert (await post(client, auth, {**partial, "amount": "3.00"}, "first", CASH)).json() == first.json()
    assert (await post(client, auth, {**partial, "amount": "4"}, "first", CASH)).status_code == 409
    assert (await post(client, auth, {**partial, "amount": "7.01"}, "over", CASH)).status_code == 409
    assert (await post(client, auth, {**partial, "amount": "7"}, "rest", CASH)).status_code == 201
    assert (await client.get(FRIENDS, headers=auth)).json()[0]["balances"] == {"INR": "0.00"}
    dashboard = (await client.get(DASHBOARD, headers=auth)).json()
    assert (dashboard["income"], dashboard["expenses"], dashboard["total_balance"], dashboard["receivables"]) == (
        "0.00", "10.01", "89.99", "0.00",
    )
    assert dashboard["categories"] == [{"name": "Food", "amount": "10.01"}]
    assert len((await client.get(CASH, headers=auth)).json()) == 2


async def test_refund_correction_and_reversal(client: AsyncClient) -> None:
    """A correction must respect receipts; reversing an error restores the cash and debt."""
    auth, bank, bill, friend = await setup_bill(client)
    split_path = f"{SPLITS}/{bill['id']}"
    refund_path = f"{split_path}/refunds"
    payment_path = f"{TX}/{bill['transaction_id']}"
    collected = await post(client, auth, receipt(bill, friend, bank, "10"), "full", CASH)
    assert collected.status_code == 201
    assert (await client.delete(payment_path, headers=auth)).status_code == 409
    allocation = {"strategy": "EXACT", "personal_value": "15.01", "members": [{"friend_id": friend, "value": "5"}]}
    assert (await client.patch(split_path, headers=auth, json={"version": 1, "allocation": allocation})).status_code == 409
    assert (await post(client, auth, {"version": 1, "amount": "4.01"}, "refund", refund_path)).status_code == 409
    reverse_path = f"{CASH}/{collected.json()['id']}/reverse"
    reversed_event = await client.post(reverse_path, headers=auth)
    assert reversed_event.status_code == 201
    assert (await client.post(reverse_path, headers=auth)).json() == reversed_event.json()
    assert await balance(client, auth, bank) == "79.99"
    corrected = await client.patch(split_path, headers=auth, json={"version": 1, "allocation": allocation})
    assert corrected.status_code == 200, corrected.text
    assert (await client.patch(split_path, headers=auth, json={"version": 1, "allocation": allocation})).status_code == 409
    refund = await post(client, auth, {"version": 2, "amount": "4.01"}, "refund", refund_path)
    assert refund.status_code == 201, refund.text
    assert (await post(client, auth, {"version": 2, "amount": "4.01"}, "refund", refund_path)).json() == refund.json()
    payment = (await client.get(payment_path, headers=auth)).json()
    assert payment["amount"] == payment["original_amount"] == "20.01"
    assert await balance(client, auth, bank) == "84.00"
    dashboard = (await client.get(DASHBOARD, headers=auth)).json()
    assert (dashboard["income"], dashboard["expenses"], dashboard["receivables"]) == ("0.00", "12.00", "4.00")


async def test_ownership_and_concurrent_requests(client: AsyncClient) -> None:
    """Other owners cannot see references; competing collections cannot overpay."""
    auth, bank, bill, friend = await setup_bill(client)
    other = await login(client, "split-other")
    assert (await client.get(SPLITS, headers=other)).json() == []
    assert (await client.patch(f"{FRIENDS}/{friend}", headers=other, json={"archived": True})).status_code == 404
    payload = receipt(bill, friend, bank, "7")
    assert (await post(client, other, payload, "forbidden", CASH)).status_code == 404
    a, b = await asyncio.gather(
        post(client, auth, payload, "same", CASH),
        post(client, auth, payload, "same", CASH),
    )
    assert a.status_code == b.status_code == 201
    assert a.json()["id"] == b.json()["id"]
    c, d = await asyncio.gather(
        post(client, auth, {**payload, "amount": "3"}, "c", CASH),
        post(client, auth, {**payload, "amount": "3"}, "d", CASH),
    )
    assert sorted((c.status_code, d.status_code)) == [201, 409]
    assert await balance(client, auth, bank) == "89.99"


async def test_full_refund_and_canonical_void_preserve_history(client: AsyncClient) -> None:
    """A full refund closes the receivable; a separate void cancels an unpaid split."""
    auth, bank, bill, friend = await setup_bill(client)
    path = f"{SPLITS}/{bill['id']}/refunds"
    assert (await post(client, auth, {"version": 1, "amount": "20.02"}, "over", path)).status_code == 409
    assert (await post(client, auth, {"version": 1, "amount": "20.01"}, "full", path)).status_code == 201
    current = (await client.get(SPLITS, headers=auth)).json()[0]
    assert current["personal_amount"] == current["shares"][0]["outstanding_amount"] == "0.00"
    assert current["gross_amount"] == current["refunded_amount"] == "20.01"
    assert await balance(client, auth, bank) == "100.00"

    payment = await post(client, auth, draft(bank, "EXPENSE", "15"), "second-payment")
    payment_id = payment.json()["id"]
    allocation = {"strategy": "PERCENTAGE", "personal_value": "60", "members": [{"friend_id": friend, "value": "40"}]}
    request = {"transaction_id": payment_id, "version": 1, "allocation": allocation}
    assert (await client.post(SPLITS, headers=auth, json=request)).status_code == 201
    assert (await client.post(SPLITS, headers=auth, json=request)).status_code == 409
    path = f"{TX}/{payment_id}"
    edited = await client.patch(path, headers=auth, json={"version": 1, "draft": draft(bank, "EXPENSE", "5")})
    assert edited.status_code == 409
    assert (await client.delete(path, headers=auth)).status_code == 200
    historical = next(row for row in (await client.get(SPLITS, headers=auth)).json() if row["transaction_id"] == payment_id)
    assert historical["voided"] and historical["shares"][0]["outstanding_amount"] == "0.00"
    assert await balance(client, auth, bank) == "100.00"
