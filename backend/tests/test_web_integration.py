"""Browser authentication, category isolation, and dashboard ledger tests."""

from datetime import UTC, datetime
from uuid import uuid4

import pytest
from httpx import AsyncClient

API = "/api/v1"
ORIGIN = {"Origin": "https://test", "X-Canopy-Session": "1"}


async def credentials(client: AsyncClient) -> dict[str, str]:
    """Register a synthetic identity for an isolated test."""
    payload = {"email": f"user-{uuid4().hex}@example.com", "password": "Synthetic-demo-123"}
    result = await client.post(f"{API}/auth/register", json={**payload, "full_name": "Web Demo"})
    assert result.status_code == 201, result.text
    return payload


async def bearer(client: AsyncClient) -> dict[str, str]:
    """Sign in through the unmodified native bearer endpoint."""
    response = await client.post(f"{API}/auth/login", json=await credentials(client))
    assert response.status_code == 200
    return {"Authorization": f"Bearer {response.json()['access_token']}"}


@pytest.mark.asyncio
async def test_browser_session_rotation_and_csrf(client: AsyncClient) -> None:
    """Cookie rotation is same-origin, hidden from JavaScript, and revocable."""
    payload = await credentials(client)
    url = "https://test/api/v1/auth/browser"
    assert (await client.post(f"{url}/login", json=payload)).status_code == 403
    assert (await client.post(
        f"{url}/login", json=payload, headers={**ORIGIN, "Origin": "https://outside.example"}
    )).status_code == 403
    login = await client.post(f"{url}/login", json=payload, headers=ORIGIN)
    assert login.status_code == 200
    assert login.headers["Cache-Control"] == "no-store"
    assert "refresh_token" not in login.json()
    cookie = login.headers["Set-Cookie"]
    for attribute in ("HttpOnly", "Secure", "SameSite=strict", "Path=/"):
        assert attribute in cookie
    assert (await client.post(f"{url}/refresh")).status_code == 403
    refreshed = await client.post(f"{url}/refresh", headers=ORIGIN)
    assert refreshed.status_code == 200
    assert refreshed.headers["Set-Cookie"] != cookie
    headers = {**ORIGIN, "Authorization": f"Bearer {refreshed.json()['access_token']}"}
    assert (await client.post(f"{url}/logout", headers=headers)).status_code == 204
    assert (await client.post(f"{url}/refresh", headers=ORIGIN)).status_code == 401
    assert (await client.get(f"{API}/users/me", headers=headers)).status_code == 401


@pytest.mark.asyncio
async def test_category_catalog_is_owner_scoped(client: AsyncClient) -> None:
    """Defaults remain immutable and custom categories cannot cross users."""
    owner, other = await bearer(client), await bearer(client)
    defaults = (await client.get(f"{API}/categories", headers=owner)).json()
    assert defaults and all(row["built_in"] for row in defaults)
    frozen = await client.patch(
        f"{API}/categories/{defaults[0]['id']}", headers=owner, json={"name": "Changed"}
    )
    assert frozen.status_code == 409
    payload = {"name": "Weekend trips", "direction": "EXPENSE"}
    result = await client.post(f"{API}/categories", headers=owner, json=payload)
    assert result.status_code == 201
    category_id = result.json()["id"]
    duplicate = await client.post(
        f"{API}/categories", headers=owner, json={**payload, "name": " WEEKEND TRIPS "}
    )
    assert duplicate.status_code == 409
    for headers, expected in ((other, 404), (owner, 200)):
        edit = await client.patch(
            f"{API}/categories/{category_id}", headers=headers, json={"name": "Day trips"}
        )
        assert edit.status_code == expected


async def post_money(
    client: AsyncClient, headers: dict[str, str], account: str, kind: str, amount: str,
    currency: str = "INR", destination: str | None = None,
) -> dict:
    """Post a dated test payment or transfer through the canonical API."""
    response = await client.post(
        (f"{API}/accounts/transfer" if kind == "TRANSFER" else f"{API}/transactions"),
        headers={**headers, "Idempotency-Key": uuid4().hex},
        json={
            "account_id": account, "to_account_id": destination, "transaction_type": kind,
            "amount": amount, "currency": currency,
            "transaction_date": datetime(2026, 12, 1, tzinfo=UTC).isoformat(),
            "category": "Food" if kind == "EXPENSE" else None,
        },
    )
    assert response.status_code == 201, response.text
    return response.json()


@pytest.mark.asyncio
async def test_dashboard_reads_authoritative_ledger(client: AsyncClient) -> None:
    """Confirmed INR flows count once; other currencies, voids and transfers do not."""
    headers = await bearer(client)
    accounts = []
    for name, currency, opening in (("Bank", "INR", "100"), ("Cash", "INR", "0"), ("USD", "USD", "500")):
        response = await client.post(
            f"{API}/accounts", headers=headers,
            json={"name": name, "account_type": "BANK", "currency": currency, "opening_balance": opening},
        )
        assert response.status_code == 201
        accounts.append(response.json()["id"])
    await post_money(client, headers, accounts[0], "INCOME", "50")
    await post_money(client, headers, accounts[0], "EXPENSE", "20.15")
    await post_money(client, headers, accounts[0], "TRANSFER", "15", destination=accounts[1])
    await post_money(client, headers, accounts[2], "INCOME", "60", currency="USD")
    voided = await post_money(client, headers, accounts[0], "EXPENSE", "5")
    assert (await client.delete(f"{API}/transactions/{voided['id']}", headers=headers)).status_code == 200
    assert (await client.post(f"{API}/accounts/{accounts[1]}/archive", headers=headers)).status_code == 200

    pending = await client.post(
        f"{API}/transaction-candidates", headers=headers,
        json={
            "source": "SMS", "namespace": "synthetic-test", "message_id": uuid4().hex,
            "confidence": "1.0",
            "facts": {
                "amount": "500.00", "currency": "INR", "direction": "debit",
                "timestamp": "2026-12-02T08:00:00Z",
            },
        },
    )
    assert pending.status_code == 201
    sms = await client.get(f"{API}/transactions?source=SMS", headers=headers)
    assert sms.status_code == 200 and sms.json()["items"] == []
    manual = await client.get(f"{API}/transactions?source=MANUAL", headers=headers)
    assert manual.status_code == 200 and len(manual.json()["items"]) == 4
    response = await client.get(f"{API}/analytics/dashboard?month=2026-12", headers=headers)
    assert response.status_code == 200, response.text
    summary = response.json()
    assert summary["pending_count"] == 1
    assert summary["total_balance"] == "129.85"
    assert (summary["income"], summary["expenses"], summary["savings"]) == ("50.00", "20.15", "29.85")
    assert summary["categories"] == [{"name": "Food", "amount": "20.15"}]
    assert len(summary["recent_transactions"]) == 3
    assert [row["month"] for row in summary["trend"]] == [f"2026-{i:02}" for i in range(7, 13)]
