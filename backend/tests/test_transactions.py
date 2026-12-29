"""Ledger invariants using the existing database-backed HTTP fixture."""

import asyncio
import os
from collections.abc import Mapping

import pytest
from httpx import AsyncClient, Response

from tests.test_accounts import login

TX = "/api/v1/transactions"
ACCOUNTS = "/api/v1/accounts"
CANDIDATES = "/api/v1/transaction-candidates"
WHEN = "2026-12-12T12:00:00Z"


async def account(
    client: AsyncClient, auth: dict[str, str], name: str, amount: str = "0"
) -> str:
    """Create a synthetic bank position."""
    response = await client.post(
        ACCOUNTS,
        headers=auth,
        json={
            "name": name,
            "account_type": "BANK",
            "opening_balance": amount,
        },
    )
    assert response.status_code == 201
    return response.json()["id"]


async def balance(client: AsyncClient, auth: dict[str, str], account_id: str) -> str:
    """Read the authoritative account balance."""
    return (await client.get(f"{ACCOUNTS}/{account_id}", headers=auth)).json()[
        "current_balance"
    ]


def draft(account_id: str, kind: str, amount: str, **fields: str) -> dict[str, str]:
    """Build a synthetic exact-money posting."""
    return {
        "account_id": account_id,
        "transaction_type": kind,
        "amount": amount,
        "currency": "INR",
        "transaction_date": WHEN,
        **fields,
    }


async def post(
    client: AsyncClient,
    auth: dict[str, str],
    data: Mapping[str, str | int],
    key: str,
    path: str = TX,
) -> Response:
    """Submit a keyed ledger request."""
    return await client.post(path, headers={**auth, "Idempotency-Key": key}, json=dict(data))


@pytest.mark.asyncio
async def test_create_edit_void_search_and_ownership(client: AsyncClient) -> None:
    """Each confirmed posting contributes exactly one reversible effect."""
    auth, other = (
        await login(client, "ledger-owner"),
        await login(client, "ledger-other"),
    )
    bank = await account(client, auth, "Bank")
    incoming = draft(bank, "INCOME", "100.25")
    assert (await post(client, auth, incoming, "income")).status_code == 201
    expense = draft(bank, "EXPENSE", "10.34", category="Food", description="Lunch 100%")
    first = await post(client, auth, expense, "expense")
    assert first.status_code == 201
    item = first.json()
    assert (await post(client, auth, expense, "expense")).json()["id"] == item["id"]
    assert (
        await post(client, auth, {**expense, "amount": "5"}, "expense")
    ).status_code == 409
    assert await balance(client, auth, bank) == "89.91"
    path = f"{TX}/{item['id']}"
    assert (await client.get(path, headers=other)).status_code == 404
    assert (await client.delete(path, headers=other)).status_code == 404
    updated = await client.patch(
        path,
        headers=auth,
        json={
            "version": 1,
            "draft": {**expense, "amount": "20.01"},
        },
    )
    assert updated.status_code == 200
    assert updated.json()["original_amount"] == "10.34"
    assert await balance(client, auth, bank) == "80.24"
    matching = await client.get(
        TX,
        headers=auth,
        params={
            "q": "100%",
            "category": "food",
            "type": "EXPENSE",
            "account_id": bank,
            "min_amount": "20",
            "max_amount": "20.01",
            "date_from": WHEN,
            "date_to": WHEN,
            "limit": 1,
        },
    )
    assert [row["id"] for row in matching.json()["items"]] == [item["id"]]
    assert (await client.delete(path, headers=auth)).json()["status"] == "VOIDED"
    assert (await client.delete(path, headers=auth)).json()["status"] == "VOIDED"
    assert await balance(client, auth, bank) == "100.25"
    detail = (await client.get(path, headers=auth)).json()
    assert [row["operation"] for row in detail["audit"]] == ["CREATE", "EDIT", "VOID"]
    assert detail["sources"][0]["source"] == "MANUAL"


@pytest.mark.asyncio
async def test_transfer_is_atomic_and_not_income(client: AsyncClient) -> None:
    """Retries must not double-post either leg, and overdrafts are permitted."""
    auth = await login(client, "transfer-owner")
    bank, wallet = (
        await account(client, auth, "Bank", "30"),
        await account(client, auth, "Wallet"),
    )
    path = f"{ACCOUNTS}/transfer"
    transfer = draft(bank, "TRANSFER", "12.34", to_account_id=wallet)
    first = await post(client, auth, transfer, "transfer", path)
    assert first.status_code == 201
    assert (await post(client, auth, transfer, "transfer", path)).json()[
        "id"
    ] == first.json()["id"]
    over = await post(client, auth, {**transfer, "amount": "20"}, "overdraft", path)
    assert over.status_code == 201
    assert await balance(client, auth, bank) == "-2.34"
    assert await balance(client, auth, wallet) == "32.34"
    assert (await client.delete(f"{TX}/{over.json()['id']}", headers=auth)).status_code == 200
    assert await balance(client, auth, bank) == "17.66"
    assert await balance(client, auth, wallet) == "12.34"
    assert (await client.get(TX, headers=auth, params={"type": "EXPENSE"})).json()[
        "items"
    ] == []
    assert (await client.get(TX, headers=auth, params={"type": "INCOME"})).json()[
        "items"
    ] == []
    entry = first.json()
    edited = await client.patch(
        f"{TX}/{entry['id']}",
        headers=auth,
        json={
            "version": 1,
            "draft": {**transfer, "amount": "11.00"},
        },
    )
    assert edited.status_code == 200
    assert await balance(client, auth, bank) == "19.00"
    assert await balance(client, auth, wallet) == "11.00"
    assert (await client.delete(f"{TX}/{entry['id']}", headers=auth)).json()[
        "status"
    ] == "VOIDED"
    assert await balance(client, auth, bank) == "30.00"
    assert await balance(client, auth, wallet) == "0.00"


async def candidate(
    client: AsyncClient,
    auth: dict[str, str],
    source: str,
    message_id: str,
) -> dict:
    """Stage a synthetic normalized observation, never a message body."""
    response = await client.post(
        CANDIDATES,
        headers=auth,
        json={
            "source": source,
            "namespace": "synthetic",
            "message_id": message_id,
            "confidence": "0.95",
            "facts": {
                "amount": "9.70",
                "currency": "INR",
                "direction": "debit",
                "timestamp": WHEN,
            },
        },
    )
    assert response.status_code == 201
    return response.json()


@pytest.mark.asyncio
async def test_pending_confirm_reject_and_attach_provenance(
    client: AsyncClient,
) -> None:
    """Only confirmation posts; another source can be matched explicitly without posting."""
    auth = await login(client, "review-owner")
    bank = await account(client, auth, "Bank", "30")
    sms = await candidate(client, auth, "SMS", "a")
    assert (await candidate(client, auth, "SMS", "a"))["id"] == sms["id"]
    assert await balance(client, auth, bank) == "30.00"
    decisions = f"{CANDIDATES}/{sms['id']}/decisions"
    review = await client.patch(
        f"{CANDIDATES}/{sms['id']}",
        headers=auth,
        json={
            "version": sms["version"],
            "draft": draft(bank, "EXPENSE", "9.70"),
        },
    )
    body = {"version": review.json()["version"], "action": "CONFIRM"}
    confirmed = await client.post(decisions, headers=auth, json=body)
    assert confirmed.status_code == 200
    txid = confirmed.json()["transaction_id"]
    assert (
        await client.post(decisions, headers=auth, json=body)
    ).json() == confirmed.json()
    for message, action in (("b", "DUPLICATE"), ("c", "REJECT")):
        entry = await candidate(client, auth, "GMAIL", message)
        payload = {"version": entry["version"], "action": action}
        if action == "DUPLICATE":
            payload["transaction_id"] = txid
        result = await client.post(
            f"{CANDIDATES}/{entry['id']}/decisions", headers=auth, json=payload
        )
        assert result.json()["status"] == ("REJECTED" if action == "REJECT" else action)
    assert await balance(client, auth, bank) == "20.30"
    detail = (await client.get(f"{TX}/{txid}", headers=auth)).json()
    assert {source["source"] for source in detail["sources"]} == {"SMS", "GMAIL"}


@pytest.mark.asyncio
@pytest.mark.skipif(
    os.getenv("TEST_POSTGRES") != "1", reason="requires PostgreSQL row locks"
)
async def test_concurrent_edits_apply_one_delta(client: AsyncClient) -> None:
    """The first writer wins; an editor using the stale revision cannot mutate balances."""
    auth = await login(client, "concurrent-ledger")
    bank = await account(client, auth, "Bank", "50")
    initial = draft(bank, "EXPENSE", "5")
    created = await post(client, auth, initial, "concurrent")
    path = f"{TX}/{created.json()['id']}"
    results = await asyncio.gather(
        *(
            client.patch(
                path,
                headers=auth,
                json={"version": 1, "draft": {**initial, "amount": amount}},
            )
            for amount in ("6", "7")
        )
    )
    assert sorted(result.status_code for result in results) == [200, 409]
    assert await balance(client, auth, bank) in ("43.00", "44.00")


@pytest.mark.asyncio
@pytest.mark.skipif(
    os.getenv("TEST_POSTGRES") != "1", reason="requires PostgreSQL row locks"
)
async def test_concurrent_retries_and_transfers_do_not_double_post(
    client: AsyncClient,
) -> None:
    """Two identical keys post once; competing transfers cannot overdraw an account."""
    auth = await login(client, "concurrent-transfer")
    bank = await account(client, auth, "Bank", "20")
    wallet = await account(client, auth, "Wallet")
    income = draft(bank, "INCOME", "2.10")
    left, right = await asyncio.gather(
        *(post(client, auth, income, "same-key") for _ in range(2))
    )
    assert left.status_code == right.status_code == 201
    assert left.json()["id"] == right.json()["id"]
    transfer = draft(bank, "TRANSFER", "12.00", to_account_id=wallet)
    results = await asyncio.gather(
        *(
            post(client, auth, transfer, f"transfer-{n}", f"{ACCOUNTS}/transfer")
            for n in range(2)
        )
    )
    assert sorted(result.status_code for result in results) == [201, 201]
    assert await balance(client, auth, bank) == "-1.90"
    assert await balance(client, auth, wallet) == "24.00"


@pytest.mark.asyncio
async def test_review_changes_keep_original_source_amount_and_credit_card_debt(
    client: AsyncClient,
) -> None:
    """An imported charge is zero-impact before confirmation and exact after review."""
    auth = await login(client, "ledger-card")
    card = (
        await client.post(
            ACCOUNTS,
            headers=auth,
            json={
                "name": "Card",
                "account_type": "CREDIT_CARD",
                "opening_balance": "-3.15",
            },
        )
    ).json()["id"]
    entry = await candidate(client, auth, "SMS", "card-charge")
    assert await balance(client, auth, card) == "-3.15"
    result = await client.post(
        f"{CANDIDATES}/{entry['id']}/decisions",
        headers=auth,
        json={
            "version": entry["version"],
            "action": "CONFIRM",
            "draft": draft(card, "EXPENSE", "8.05"),
        },
    )
    assert result.status_code == 200
    detail = (
        await client.get(f"{TX}/{result.json()['transaction_id']}", headers=auth)
    ).json()
    assert detail["amount"] == "8.05"
    assert (
        detail["original_amount"] == detail["sources"][0]["facts"]["amount"] == "9.70"
    )
    assert await balance(client, auth, card) == "-11.20"
