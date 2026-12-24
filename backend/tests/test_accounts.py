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
