"""Exercise the two authenticated ingestion paths and one canonical ledger."""

import asyncio
import os
from uuid import uuid4

import pytest
from httpx import AsyncClient, Request, Response

from tests.test_email_connections import BASE, GoogleMock, gmail as gmail_fixture, identity, link  # noqa: F401
from tests.test_gmail_import import RANGE, message
from tests.test_transactions import CANDIDATES, TX, balance, draft

TIME = "2026-02-01T13:45:00Z"
REFERENCE = "385602401234"


def alert(amount: str, reference: str = REFERENCE) -> str:
    """Generate one supported bank alert using synthetic inputs."""
    return f"INR {amount} debited from A/c XX4321 at SYNTHETIC STORE on {TIME}. UPI Ref {reference}."


def mock_mail(google: GoogleMock, samples: dict[str, str]) -> None:
    """Expose synthetic messages through the same Gmail adapter used in Phase 07A."""
    def respond(request: Request) -> Response:
        message_id = request.url.path.rsplit("/", 1)[1]
        if message_id == "messages":
            return Response(200, json={"messages": [{"id": identifier} for identifier in samples]})
        return message(message_id, body=samples[message_id])

    google.mailbox = respond


async def sms(
    client: AsyncClient, headers: dict[str, str], identifier: str,
    amount: str = "1200", reference: str | None = REFERENCE,
) -> dict:
    """Submit the same normalized contract as Android, never an SMS string."""
    response = await client.post(CANDIDATES, headers=headers, json={
        "source": "SMS", "namespace": "synthetic-device", "message_id": identifier,
        "confidence": "0.9", "facts": {
            "amount": amount, "currency": "INR", "direction": "debit", "timestamp": TIME,
            "merchant": "SYNTHETIC STORE", "account_reference": "4321", "external_reference": reference,
        },
    })
    assert response.status_code == 201, response.text
    return response.json()


async def run_import(client: AsyncClient, headers: dict[str, str], batch_id: str) -> dict:
    """Advance one mocked historical batch and verify it completed."""
    response = await client.post(f"{BASE}/sync", headers=headers, json=RANGE | {"batch_id": batch_id})
    assert response.status_code == 200, response.text
    assert response.json()["status"] == "completed"
    return response.json()


async def pending(client: AsyncClient, headers: dict[str, str]) -> list[dict]:
    """Read the authoritative pending page."""
    response = await client.get(CANDIDATES, headers=headers)
    assert response.status_code == 200, response.text
    return response.json()["items"]


async def decide(client: AsyncClient, headers: dict[str, str], row: dict, **decision: object) -> Response:
    """Use the published versioned review decision API."""
    return await client.post(f"{CANDIDATES}/{row['id']}/decisions", headers=headers, json={
        "version": row["version"], **decision,
    })


async def client_sessions(client: AsyncClient) -> tuple[dict[str, str], dict[str, str]]:
    """Create two independent bearer sessions for one synthetic account."""
    login = {"email": f"cross-client-{uuid4()}@example.com", "password": "Synthetic-07B-123"}
    registered = await client.post("/api/v1/auth/register", json={**login, "full_name": "Synthetic owner"})
    assert registered.status_code == 201, registered.text
    first = await client.post("/api/v1/auth/login", json=login)
    second = await client.post("/api/v1/auth/login", json=login)
    assert first.status_code == second.status_code == 200
    assert first.json()["access_token"] != second.json()["access_token"]
    return (
        {"Authorization": "Bearer " + first.json()["access_token"]},
        {"Authorization": "Bearer " + second.json()["access_token"]},
    )


@pytest.mark.skipif(os.getenv("TEST_POSTGRES") != "1", reason="Exercises PostgreSQL row locks")
async def test_concurrent_ingestion_and_confirmation_feed_existing_split(
    gmail: tuple[AsyncClient, GoogleMock],
) -> None:
    """Concurrent source arrivals auto-post once, auto-link provenance, and feed the split."""
    client, google = gmail
    headers, second_client = await client_sessions(client)
    other = await identity(client)
    assert (await link(client, google, headers)).status_code == 200
    bank_res = await client.post("/api/v1/accounts", headers=headers, json={
        "name": "Synthetic bank", "account_type": "BANK", "opening_balance": "4000",
        "account_number_suffix": "4321",
    })
    assert bank_res.status_code == 201, bank_res.text
    bank = bank_res.json()["id"]
    mock_mail(google, {"paired": alert("1200")})
    batch_id = str(uuid4())
    email_import, text = await asyncio.gather(
        run_import(client, headers, batch_id), sms(client, headers, "paired-sms"),
    )
    assert email_import["staged"] == 1
    assert (await sms(client, headers, "paired-sms"))["id"] == text["id"]
    assert (await run_import(client, headers, str(uuid4())))["duplicates"] == 1
    assert not await pending(client, second_client)
    assert (await client.get(f"{CANDIDATES}/{text['id']}/matches", headers=other)).status_code == 404
    assert (await client.get(f"{BASE}/sync/{batch_id}", headers=other)).status_code == 404
    assert not (await client.get(f"{BASE}/sync", headers=other)).json()
    assert len((await client.get(f"{BASE}/sync", headers=headers)).json()) == 2

    items = (await client.get(TX, headers=second_client)).json()["items"]
    assert len(items) == 1
    transaction_id = items[0]["id"]
    posting = (await client.get(f"{TX}/{transaction_id}", headers=second_client)).json()
    assert {source["source"] for source in posting["sources"]} == {"SMS", "GMAIL"}
    assert any((source["reconciliation"] or {}).get("method") == "AUTOMATIC" for source in posting["sources"])
    friend = await client.post("/api/v1/friends", headers=headers, json={"name": "Synthetic friend"})
    split = await client.post("/api/v1/splits", headers=headers, json={
        "transaction_id": transaction_id, "version": posting["version"],
        "allocation": {"strategy": "EQUAL", "members": [{"friend_id": friend.json()["id"]}]},
    })
    assert split.status_code == 201, split.text
    assert split.json()["personal_amount"] == "600.00"
    assert await balance(client, headers, bank) == "2800.00"


async def test_late_gmail_observation_attaches_to_confirmed_sms(
    gmail: tuple[AsyncClient, GoogleMock],
) -> None:
    """A late Gmail alert changes provenance, never balance or the posting ID."""
    client, google = gmail
    headers = await identity(client)
    assert (await link(client, google, headers)).status_code == 200
    original = await sms(client, headers, "previous-sms")
    assert original["status"] == "CONFIRMED"
    tx_id = original["transaction_id"]
    posting = (await client.get(f"{TX}/{tx_id}", headers=headers)).json()
    bank = posting["account_id"]
    mock_mail(google, {"late-email": alert("1200")})
    await run_import(client, headers, str(uuid4()))
    assert not await pending(client, headers)
    transactions = (await client.get(TX, headers=headers)).json()["items"]
    assert len(transactions) == 1
    assert transactions[0]["id"] == tx_id
    assert {source["source"] for source in transactions[0]["sources"]} == {"SMS", "GMAIL"}
    assert await balance(client, headers, bank) == "-1200.00"


async def test_late_gmail_after_amount_correction_requires_duplicate_review(
    gmail: tuple[AsyncClient, GoogleMock],
) -> None:
    """Corrections must not hide strong source evidence of an already posted payment."""
    client, google = gmail
    headers = await identity(client)
    assert (await link(client, google, headers)).status_code == 200
    original = await sms(client, headers, "corrected-sms")
    assert original["status"] == "CONFIRMED"
    payment_id = original["transaction_id"]
    posting = (await client.get(f"{TX}/{payment_id}", headers=headers)).json()
    bank = posting["account_id"]
    corrected = draft(bank, "EXPENSE", "1150", transaction_date=TIME)
    edited = await client.patch(f"{TX}/{payment_id}", headers=headers, json={
        "version": posting["version"], "draft": corrected,
    })
    assert edited.status_code == 200, edited.text

    mock_mail(google, {"late-email": alert("1200")})
    await run_import(client, headers, str(uuid4()))
    [email] = await pending(client, headers)
    path = f"{CANDIDATES}/{email['id']}/matches"
    [match] = (await client.get(path, headers=headers)).json()
    assert match["transaction_id"] == payment_id
    assert "POSTING_AMOUNT_DIFFERS" in match["reasons"]
    blocked = await decide(client, headers, email, action="CONFIRM", draft=corrected)
    assert blocked.status_code == 409 and blocked.json()["code"] == "POTENTIAL_DUPLICATE"
    attached = await decide(client, headers, email, action="DUPLICATE", transaction_id=payment_id)
    assert attached.status_code == 200, attached.text
    [payment] = (await client.get(TX, headers=headers)).json()["items"]
    assert payment["amount"] == "1150.00"
    assert {item["source"] for item in payment["sources"]} == {"SMS", "GMAIL"}
    assert await balance(client, headers, bank) == "-1150.00"


@pytest.mark.parametrize("resolve", ["link", "separate"])
async def test_uncertain_match_requires_explicit_review(
    gmail: tuple[AsyncClient, GoogleMock], resolve: str,
) -> None:
    """Keep uncertain matches in Needs review and preserve a different equal payment."""
    client, google = gmail
    headers = await identity(client)
    assert (await link(client, google, headers)).status_code == 200
    sms_row = await sms(client, headers, "partial-ref", "200", None)
    unrelated = await sms(client, headers, "unrelated", "200", "SAMPLE200999")
    assert sms_row["status"] == "CONFIRMED" and unrelated["status"] == "CONFIRMED"
    bank = (await client.get(f"{TX}/{sms_row['transaction_id']}", headers=headers)).json()["account_id"]
    mock_mail(google, {"uncertain": alert("200")})
    await run_import(client, headers, str(uuid4()))
    rows = await pending(client, headers)
    assert len(rows) == 1
    email_row = rows[0]
    assert email_row["source"] == "GMAIL"
    hints = (await client.get(f"{CANDIDATES}/{email_row['id']}/matches", headers=headers)).json()
    assert [item["transaction_id"] for item in hints] == [sms_row["transaction_id"]]
    assert "REFERENCE_MISSING" in hints[0]["reasons"]
    request = {"action": "CONFIRM", "draft": draft(bank, "EXPENSE", "200")}
    blocked = await decide(client, headers, email_row, **request)
    assert blocked.status_code == 409 and blocked.json()["code"] == "POTENTIAL_DUPLICATE"
    if resolve == "link":
        linked = await decide(
            client, headers, email_row, action="DUPLICATE", transaction_id=sms_row["transaction_id"],
        )
        assert linked.status_code == 200, linked.text
        assert not await pending(client, headers)
        updated = (await client.get(f"{TX}/{sms_row['transaction_id']}", headers=headers)).json()
        assert len(updated["sources"]) == 2
        assert await balance(client, headers, bank) == "-400.00"
    else:
        approved = await decide(client, headers, email_row, **request, allow_separate=True)
        assert approved.status_code == 200, approved.text
        assert not await pending(client, headers)
        assert await balance(client, headers, bank) == "-600.00"


async def test_equal_amounts_and_adjustments_remain_independent(
    gmail: tuple[AsyncClient, GoogleMock],
) -> None:
    """A different ₹200 reference and real adjustment-shaped inputs never share debit provenance."""
    client, google = gmail
    headers = await identity(client)
    assert (await link(client, google, headers)).status_code == 200
    original = await sms(client, headers, "legitimate-debit", "200")
    assert original["status"] == "CONFIRMED"
    mock_mail(google, {
        "another-payment": alert("200", "987654321098"),
        "refund": f"Refund of INR 200 credited to A/c XX4321 on {TIME}. Ref {REFERENCE}.",
        "reversal": f"Reversal of INR 200 credited to A/c XX4321 on {TIME}. Ref {REFERENCE}.",
    })
    progress = await run_import(client, headers, str(uuid4()))
    assert progress["staged"] == 3
    rows = await pending(client, headers)
    assert sorted(row["facts"]["kind"] for row in rows) == ["refund", "reversal"]
    assert all(len(row["sources"]) == 1 for row in rows)
    assert not (await client.get(f"{CANDIDATES}/{original['id']}/matches", headers=headers)).json()
    posted = (await client.get(TX, headers=headers)).json()["items"]
    assert len(posted) == 2
    assert all(item["amount"] == "200.00" and len(item["sources"]) == 1 for item in posted)
    assert {item["sources"][0]["source"] for item in posted} == {"SMS", "GMAIL"}
