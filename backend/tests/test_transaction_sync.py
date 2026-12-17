"""Exercise Android's persisted mutation protocol against the canonical ledger."""

import asyncio
import os
from uuid import uuid4

import pytest
from httpx import AsyncClient

from tests.test_accounts import login
from tests.test_split_ledger import CASH, DASHBOARD, receipt, setup_bill
from tests.test_transactions import TX, account, balance, draft, post


@pytest.mark.asyncio
async def test_edit_replay_acknowledges_the_applied_revision(client: AsyncClient) -> None:
    """A lost edit response must not give a dependent edit somebody else's version."""
    auth = await login(client, "offline-replay")
    bank = await account(client, auth, "Synthetic Bank", "100")
    original = draft(bank, "EXPENSE", "10")
    creation_key = str(uuid4())
    created = (await post(client, auth, original, creation_key)).json()
    path = f"{TX}/{created['id']}"
    first_edit = {"version": 1, "draft": {**original, "amount": "12"}}
    keyed = {**auth, "Idempotency-Key": str(uuid4())}
    assert (await client.patch(path, headers=keyed, json=first_edit)).json()["version"] == 2
    newer = {"version": 2, "draft": {**original, "amount": "15"}}
    assert (await client.patch(path, headers=auth, json=newer)).json()["version"] == 3

    replay = await client.patch(path, headers=keyed, json=first_edit)
    assert replay.status_code == 200
    assert (replay.json()["version"], replay.json()["amount"]) == (2, "12.00")
    assert [entry["version"] for entry in replay.json()["audit"]] == [1, 2]
    create_replay = (await post(client, auth, original, creation_key)).json()
    assert (create_replay["id"], create_replay["version"]) == (created["id"], 3)
    rejected = await client.patch(path, headers=keyed, json=newer)
    assert (rejected.status_code, rejected.json()["code"]) == (409, "IDEMPOTENCY_CONFLICT")
    stale = await client.patch(path, headers={**auth, "Idempotency-Key": str(uuid4())}, json=newer)
    assert (stale.status_code, stale.json()["code"]) == (409, "VERSION_CONFLICT")
    assert await balance(client, auth, bank) == "85.00"


@pytest.mark.asyncio
@pytest.mark.skipif(os.getenv("TEST_POSTGRES") != "1", reason="requires PostgreSQL row locks")
async def test_concurrent_delivery_and_competing_edits(client: AsyncClient) -> None:
    """Only one financial effect and one winning revision can commit."""
    auth = await login(client, "offline-race")
    bank = await account(client, auth, "Synthetic Bank", "100")
    original = draft(bank, "EXPENSE", "8")
    creation_key = str(uuid4())
    created = await asyncio.gather(*(post(client, auth, original, creation_key) for _ in range(2)))
    assert [response.status_code for response in created] == [201, 201]
    assert created[0].json()["id"] == created[1].json()["id"]
    path = f"{TX}/{created[0].json()['id']}"
    edit = {"version": 1, "draft": {**original, "amount": "10"}}
    repeated = {**auth, "Idempotency-Key": str(uuid4())}
    duplicates = await asyncio.gather(*(client.patch(path, headers=repeated, json=edit) for _ in range(2)))
    assert [response.status_code for response in duplicates] == [200, 200]
    assert all(response.json()["version"] == 2 for response in duplicates)
    rivals = await asyncio.gather(*(
        client.patch(path, headers={**auth, "Idempotency-Key": str(uuid4())},
                     json={"version": 2, "draft": {**original, "amount": amount}})
        for amount in ("11", "14")
    ))
    assert sorted(response.status_code for response in rivals) == [200, 409]
    winner = next(response.json() for response in rivals if response.status_code == 200)
    final = (await client.get(path, headers=auth)).json()
    assert [entry["version"] for entry in final["audit"]] == [1, 2, 3]
    assert final["amount"] == winner["amount"]
    assert await balance(client, auth, bank) == {"11.00": "89.00", "14.00": "86.00"}[winner["amount"]]


@pytest.mark.asyncio
@pytest.mark.skipif(os.getenv("TEST_POSTGRES") != "1", reason="requires PostgreSQL")
async def test_replayed_split_edit_does_not_change_attribution_or_receipts(client: AsyncClient) -> None:
    """Replayed metadata is harmless; a rejected financial edit retains all canonical totals."""
    auth, bank, bill, friend = await setup_bill(client)
    assert (await post(client, auth, receipt(bill, friend, bank, "3"), "receipt", CASH)).status_code == 201
    path = f"{TX}/{bill['transaction_id']}"
    before = (await client.get(DASHBOARD, headers=auth)).json()
    posting = (await client.get(path, headers=auth)).json()
    request = {"version": posting["version"], "draft": draft(
        bank, "EXPENSE", "20.01", category="Food", notes="Synthetic correction",
    )}
    keyed = {**auth, "Idempotency-Key": str(uuid4())}
    first = await client.patch(path, headers=keyed, json=request)
    replay = await client.patch(path, headers=keyed, json=request)
    assert first.status_code == replay.status_code == 200
    assert first.json()["version"] == replay.json()["version"] == posting["version"] + 1
    rejected = await client.patch(path, headers={**auth, "Idempotency-Key": str(uuid4())}, json={
        "version": first.json()["version"], "draft": {**request["draft"], "amount": "25"},
    })
    assert (rejected.status_code, rejected.json()["code"]) == (409, "SPLIT_PAYMENT_LOCKED")
    after = (await client.get(DASHBOARD, headers=auth)).json()
    for field in ("income", "expenses", "receivables", "total_balance"):
        assert after[field] == before[field]
    assert (after["expenses"], after["receivables"], after["total_balance"]) == ("10.01", "7.00", "82.99")


@pytest.mark.asyncio
async def test_rejected_authentication_does_not_consume_mutation_key(client: AsyncClient) -> None:
    """The same saved request can resume after a new login without a duplicate."""
    alias = "offline-session"
    auth = await login(client, alias)
    bank = await account(client, auth, "Synthetic Bank", "100")
    key = str(uuid4())
    payload = draft(bank, "EXPENSE", "9")
    assert (await client.post("/api/v1/auth/logout", headers=auth)).status_code == 204
    assert (await post(client, auth, payload, key)).status_code == 401
    token_response = await client.post("/api/v1/auth/login", json={
        "email": f"{alias}@example.com", "password": "Synthetic123!",
    })
    assert token_response.status_code == 200
    resumed = {"Authorization": f"Bearer {token_response.json()['access_token']}"}
    assert await balance(client, resumed, bank) == "100.00"
    first = await post(client, resumed, payload, key)
    replay = await post(client, resumed, payload, key)
    assert first.status_code == replay.status_code == 201
    assert first.json()["id"] == replay.json()["id"]
    assert await balance(client, resumed, bank) == "91.00"
