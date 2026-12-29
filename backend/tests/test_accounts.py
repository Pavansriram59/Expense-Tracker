"""Account contract tests against the shared database-backed API fixture."""

import pytest
from httpx import AsyncClient

URL = "/api/v1/accounts"


async def login(client: AsyncClient, alias: str) -> dict[str, str]:
    """Create a synthetic user and return their bearer header."""
    credentials = {"email": f"{alias}@example.com", "password": "Synthetic123!"}
    assert (await client.post("/api/v1/auth/register", json={
        **credentials, "full_name": "Synthetic User",
    })).status_code == 201
    response = await client.post("/api/v1/auth/login", json=credentials)
    assert response.status_code == 200
    return {"Authorization": f"Bearer {response.json()['access_token']}"}


@pytest.mark.asyncio
async def test_account_lifecycle_and_ownership(client: AsyncClient) -> None:
    """Only the owner can access an account; archival preserves its position."""
    owner = await login(client, "account-owner")
    other = await login(client, "account-other")
    response = await client.post(URL, headers=owner, json={
        "name": "  Daily card  ", "account_type": "CREDIT_CARD",
        "opening_balance": "-120.05", "account_number_suffix": "0007",
    })
    assert response.status_code == 201
    account = response.json()
    assert account["name"] == "Daily card"
    assert account["opening_balance"] == account["current_balance"] == "-120.05"
    assert account["currency"] == "INR"
    path = f"{URL}/{account['id']}"
    assert (await client.get(path, headers=owner)).json() == account
    assert (await client.get(URL)).status_code == 401
    assert (await client.get(URL, headers=other)).json() == []
    assert (await client.get(path, headers=other)).status_code == 404
    assert (await client.patch(path, headers=other, json={"name": "Other"})).status_code == 404
    assert (await client.post(f"{path}/archive", headers=other)).status_code == 404
    changed = await client.patch(path, headers=owner, json={
        "name": "Travel card", "account_number_suffix": None,
    })
    assert changed.status_code == 200
    assert changed.json()["name"] == "Travel card"
    assert changed.json()["account_number_suffix"] is None
    assert changed.json()["current_balance"] == "-120.05"
    archived = (await client.post(f"{path}/archive", headers=owner)).json()
    assert archived["archived_at"]
    assert (await client.post(f"{path}/archive", headers=owner)).json() == archived
    assert (await client.get(URL, headers=owner)).json() == [archived]
    assert (await client.patch(path, headers=owner, json={"name": "No"})).status_code == 409


@pytest.mark.asyncio
@pytest.mark.parametrize(("kind", "amount"), [
    ("UNKNOWN", "0"), ("CREDIT_CARD", "1.00"), ("BANK", "-1"),
    ("CASH", 0.1), ("CASH", "0.001"), ("CASH", "1000000000000"),
])
async def test_invalid_opening_position(client: AsyncClient, kind: str, amount: str | float) -> None:
    """Reject unsupported types, unrepresentable wire values, and invalid signs."""
    owner = await login(client, "invalid-opening")
    response = await client.post(URL, headers=owner, json={
        "name": "Account", "account_type": kind, "opening_balance": amount,
    })
    assert response.status_code == 422


@pytest.mark.asyncio
async def test_edit_opening_balance_recomputes_current_from_confirmed_transactions(
    client: AsyncClient,
) -> None:
    """Editing opening balance recomputes current balance from non-voided ledger effects."""
    owner = await login(client, "edit-opening")
    bank = (await client.post(URL, headers=owner, json={
        "name": "HDFC Bank", "account_type": "BANK", "opening_balance": "0.00",
    })).json()
    wallet = (await client.post(URL, headers=owner, json={
        "name": "Wallet", "account_type": "CASH", "opening_balance": "0.00",
    })).json()
    tx_url = "/api/v1/transactions"
    date = "2026-12-25T10:00:00Z"

    # Expense exceeding 0.00 bank balance succeeds (no insufficient-funds block).
    expense = await client.post(tx_url, headers=owner | {"Idempotency-Key": "exp-1"}, json={
        "account_id": bank["id"], "transaction_type": "EXPENSE",
        "amount": "272.00", "currency": "INR", "transaction_date": date,
    })
    assert expense.status_code == 201
    assert (await client.get(f"{URL}/{bank['id']}", headers=owner)).json()["current_balance"] == "-272.00"

    assert (await client.post(tx_url, headers=owner | {"Idempotency-Key": "inc-1"}, json={
        "account_id": bank["id"], "transaction_type": "INCOME",
        "amount": "100.00", "currency": "INR", "transaction_date": date,
    })).status_code == 201
    assert (await client.post(f"{URL}/transfer", headers=owner | {"Idempotency-Key": "tr-1"}, json={
        "account_id": bank["id"], "to_account_id": wallet["id"], "transaction_type": "TRANSFER",
        "amount": "50.00", "currency": "INR", "transaction_date": date,
    })).status_code == 201
    voided = (await client.post(tx_url, headers=owner | {"Idempotency-Key": "void-1"}, json={
        "account_id": bank["id"], "transaction_type": "EXPENSE",
        "amount": "999.00", "currency": "INR", "transaction_date": date,
    })).json()
    assert (await client.delete(f"{tx_url}/{voided['id']}", headers=owner)).status_code == 200

    # Net confirmed effects on bank: -272 + 100 - 50 = -222.00.
    updated = await client.patch(f"{URL}/{bank['id']}", headers=owner, json={"opening_balance": "1000.00"})
    assert updated.status_code == 200
    assert updated.json()["opening_balance"] == "1000.00"
    assert updated.json()["current_balance"] == "778.00"

    # Re-editing opening balance downward recomputes cleanly (even if current goes negative).
    lowered = await client.patch(f"{URL}/{bank['id']}", headers=owner, json={"opening_balance": "100.00"})
    assert lowered.status_code == 200
    assert lowered.json()["opening_balance"] == "100.00"
    assert lowered.json()["current_balance"] == "-122.00"

    assert (await client.patch(f"{URL}/{bank['id']}", headers=owner, json={"opening_balance": "-5.00"})).status_code == 422
    assert (await client.patch(f"{URL}/{bank['id']}", headers=owner, json={"opening_balance": None})).status_code == 422
    assert (await client.post(f"{URL}/{bank['id']}/archive", headers=owner)).status_code == 200
    assert (await client.patch(f"{URL}/{bank['id']}", headers=owner, json={"opening_balance": "200.00"})).status_code == 409
