"""TDD tests for automatic deduplication and safe auto-posting of imported observations."""

from uuid import uuid4

from httpx import AsyncClient

from tests.test_email_connections import GoogleMock, gmail as gmail_fixture, identity, link  # noqa: F401
from tests.test_transactions import ACCOUNTS, CANDIDATES, TX, balance
from tests.test_unified_reconciliation import REFERENCE, TIME, alert, mock_mail, pending, run_import

SUFFIX = "4321"


async def suffixed_account(
    client: AsyncClient, headers: dict[str, str], name: str, opening: str = "5000.00",
    suffix: str = SUFFIX, currency: str = "INR",
) -> str:
    """Create a synthetic bank account linked to a 4-digit suffix."""
    response = await client.post(
        ACCOUNTS,
        headers=headers,
        json={
            "name": name,
            "account_type": "BANK",
            "currency": currency,
            "opening_balance": opening,
            "account_number_suffix": suffix,
        },
    )
    assert response.status_code == 201, response.text
    return response.json()["id"]


async def post_sms(
    client: AsyncClient,
    headers: dict[str, str],
    message_id: str,
    *,
    amount: str = "1200.00",
    currency: str = "INR",
    direction: str | None = "debit",
    timestamp: str | None = TIME,
    account_reference: str | None = SUFFIX,
    external_reference: str | None = REFERENCE,
    merchant: str | None = "SYNTHETIC STORE",
    kind: str = "payment",
    confidence: str = "0.90",
) -> dict:
    """Submit a normalized Android SMS observation."""
    response = await client.post(
        CANDIDATES,
        headers=headers,
        json={
            "source": "SMS",
            "namespace": "synthetic-device",
            "message_id": message_id,
            "confidence": confidence,
            "facts": {
                "amount": amount,
                "currency": currency,
                "direction": direction,
                "timestamp": timestamp,
                "kind": kind,
                "account_reference": account_reference,
                "external_reference": external_reference,
                "merchant": merchant,
            },
        },
    )
    assert response.status_code == 201, response.text
    return response.json()


async def test_complete_independent_sms_auto_posts_and_is_idempotent(
    gmail: tuple[AsyncClient, GoogleMock],
) -> None:
    """A complete, high-confidence SMS matching one active account posts directly to the ledger."""
    client, _ = gmail
    headers = await identity(client)
    bank = await suffixed_account(client, headers, "Primary Bank", "5000.00")

    first = await post_sms(client, headers, "sms-auto-1", amount="750.00")
    replay = await post_sms(client, headers, "sms-auto-1", amount="750.00")

    assert first["status"] == "CONFIRMED"
    assert first["transaction_id"] is not None
    assert first["reconciliation"] == {"method": "AUTOMATIC", "reasons": ["AUTO_POSTED"]}
    assert replay["id"] == first["id"]
    assert replay["transaction_id"] == first["transaction_id"]
    assert not await pending(client, headers)

    transactions = (await client.get(TX, headers=headers)).json()["items"]
    assert len(transactions) == 1
    assert transactions[0]["id"] == first["transaction_id"]
    assert transactions[0]["amount"] == "750.00"
    assert transactions[0]["status"] == "CONFIRMED"
    assert {src["source"] for src in transactions[0]["sources"]} == {"SMS"}
    assert await balance(client, headers, bank) == "4250.00"


async def test_high_confidence_gmail_links_to_auto_posted_sms_without_duplicate(
    gmail: tuple[AsyncClient, GoogleMock],
) -> None:
    """SMS auto-posts first; the matching Gmail alert auto-links as provenance with zero double-count."""
    client, google = gmail
    headers = await identity(client)
    assert (await link(client, google, headers)).status_code == 200
    bank = await suffixed_account(client, headers, "Primary Bank", "5000.00")

    sms_row = await post_sms(client, headers, "paired-auto-sms", amount="1200.00")
    assert sms_row["status"] == "CONFIRMED"

    mock_mail(google, {"paired-auto-mail": alert("1200")})
    await run_import(client, headers, str(uuid4()))

    assert not await pending(client, headers)
    transactions = (await client.get(TX, headers=headers)).json()["items"]
    assert len(transactions) == 1
    assert transactions[0]["id"] == sms_row["transaction_id"]
    assert {src["source"] for src in transactions[0]["sources"]} == {"SMS", "GMAIL"}
    assert await balance(client, headers, bank) == "3800.00"


async def test_potential_duplicate_remains_pending_review(
    gmail: tuple[AsyncClient, GoogleMock],
) -> None:
    """A potential match with missing reference must not auto-post or auto-merge."""
    client, google = gmail
    headers = await identity(client)
    assert (await link(client, google, headers)).status_code == 200
    bank = await suffixed_account(client, headers, "Primary Bank", "5000.00")

    sms_row = await post_sms(client, headers, "ref-missing-sms", amount="200.00", external_reference=None)
    assert sms_row["status"] == "CONFIRMED"

    mock_mail(google, {"potential-mail": alert("200")})
    await run_import(client, headers, str(uuid4()))

    rows = await pending(client, headers)
    assert len(rows) == 1
    assert rows[0]["source"] == "GMAIL"
    assert rows[0]["status"] == "PENDING"
    assert await balance(client, headers, bank) == "4800.00"


async def test_incomplete_low_confidence_adjustments_and_unmapped_stay_pending(
    gmail: tuple[AsyncClient, GoogleMock],
) -> None:
    """Only complete, unambiguous, high-confidence payments auto-post; exceptions stay pending."""
    client, _ = gmail
    headers = await identity(client)
    bank = await suffixed_account(client, headers, "Primary Bank", "5000.00", suffix="4321")
    await suffixed_account(client, headers, "Archived Bank", "1000.00", suffix="8888")
    # Archive the second account via POST /api/v1/accounts/{id}/archive
    archived_list = (await client.get(ACCOUNTS, headers=headers)).json()
    archived_id = next(a["id"] for a in archived_list if a["name"] == "Archived Bank")
    assert (await client.post(f"{ACCOUNTS}/{archived_id}/archive", headers=headers)).status_code == 200

    cases = [
        ("missing-direction", {"direction": None}),
        ("missing-timestamp", {"timestamp": None}),
        ("low-confidence", {"confidence": "0.55"}),
        ("unmapped-account", {"account_reference": "9999"}),
        ("archived-account", {"account_reference": "8888"}),
        ("refund-item", {"kind": "refund", "direction": "credit"}),
        ("reversal-item", {"kind": "reversal", "direction": "credit"}),
        ("wrong-currency", {"currency": "USD"}),
    ]
    for identifier, kwargs in cases:
        row = await post_sms(client, headers, identifier, **kwargs)
        assert row["status"] == "PENDING", f"{identifier} unexpectedly got status {row['status']}"
        assert row["transaction_id"] is None

    assert len(await pending(client, headers)) == len(cases)
    assert not (await client.get(TX, headers=headers)).json()["items"]
    assert await balance(client, headers, bank) == "5000.00"
    dashboard = (await client.get("/api/v1/analytics/dashboard?month=2026-02", headers=headers)).json()
    assert dashboard["pending_count"] == len(cases)
    assert dashboard["expenses"] == "0.00"


async def test_ambiguous_account_suffix_stays_pending(
    gmail: tuple[AsyncClient, GoogleMock],
) -> None:
    """Two active accounts sharing the same 4-digit suffix in the same currency must stay pending."""
    client, _ = gmail
    headers = await identity(client)
    await suffixed_account(client, headers, "Bank One", "1000.00", suffix="5555")
    await suffixed_account(client, headers, "Bank Two", "2000.00", suffix="5555")

    row = await post_sms(client, headers, "ambiguous-suffix-sms", account_reference="5555")
    assert row["status"] == "PENDING"
    assert row["transaction_id"] is None
    assert not (await client.get(TX, headers=headers)).json()["items"]

