"""Tests for shared suffix account mapping, low-confidence auto-post, and 3-tier categorization."""

from uuid import uuid4

from httpx import AsyncClient

from tests.test_auto_post import post_sms
from tests.test_email_connections import GoogleMock, gmail as gmail_fixture, identity, link  # noqa: F401
from tests.test_transactions import ACCOUNTS, TX
from tests.test_unified_reconciliation import alert, mock_mail, pending, run_import


async def test_sms_first_auto_creates_account_and_links_late_gmail(
    gmail: tuple[AsyncClient, GoogleMock],
) -> None:
    """SMS-first auto-creates Account ••4321 and auto-posts; late Gmail links as provenance."""
    client, google = gmail
    headers = await identity(client)
    assert (await link(client, google, headers)).status_code == 200

    sms_row = await post_sms(
        client, headers, "sms-first-1", amount="1200.00", merchant="SYNTHETIC STORE",
    )
    assert sms_row["status"] == "CONFIRMED"
    assert sms_row["transaction_id"] is not None

    accounts = (await client.get(ACCOUNTS, headers=headers)).json()
    assert len([a for a in accounts if a["account_number_suffix"] == "4321"]) == 1

    mock_mail(google, {"late-gmail-1": alert("1200")})
    await run_import(client, headers, str(uuid4()))

    assert not await pending(client, headers)
    ledger = (await client.get(TX, headers=headers)).json()["items"]
    assert len(ledger) == 1
    assert ledger[0]["id"] == sms_row["transaction_id"]
    assert {src["source"] for src in ledger[0]["sources"]} == {"SMS", "GMAIL"}


async def test_gmail_first_auto_creates_account_and_links_late_sms(
    gmail: tuple[AsyncClient, GoogleMock],
) -> None:
    """Gmail-first auto-creates Account ••4321 and auto-posts; late SMS links as provenance."""
    client, google = gmail
    headers = await identity(client)
    assert (await link(client, google, headers)).status_code == 200

    mock_mail(google, {"first-gmail-1": alert("1200")})
    await run_import(client, headers, str(uuid4()))

    sms_row = await post_sms(client, headers, "late-sms-1", amount="1200.00")
    assert sms_row["status"] == "DUPLICATE"
    assert not await pending(client, headers)

    ledger = (await client.get(TX, headers=headers)).json()["items"]
    assert len(ledger) == 1
    assert {src["source"] for src in ledger[0]["sources"]} == {"SMS", "GMAIL"}


async def test_low_confidence_valid_payment_auto_posts_with_needs_check(
    gmail: tuple[AsyncClient, GoogleMock],
) -> None:
    """Structurally valid low-confidence payments auto-post with LOW_CONFIDENCE / needs_check=True."""
    client, _ = gmail
    headers = await identity(client)

    row = await post_sms(
        client, headers, "low-conf-sms",
        amount="340.00", confidence="0.55", merchant="UBER TRIP",
    )
    assert row["status"] == "CONFIRMED"
    assert row["reconciliation"]["method"] == "AUTOMATIC"
    assert "LOW_CONFIDENCE" in row["reconciliation"]["reasons"]
    assert not await pending(client, headers)

    [posting] = (await client.get(TX, headers=headers)).json()["items"]
    assert posting["needs_check"] is True
    assert posting["category"] == "Transport"

    detail = (await client.get(f"{TX}/{posting['id']}", headers=headers)).json()
    assert detail["needs_check"] is True


async def test_three_tier_categorization_and_learning(
    gmail: tuple[AsyncClient, GoogleMock],
) -> None:
    """Learned payee/VPA rule beats keyword rule; keyword rule beats None; unknown stays None."""
    client, _ = gmail
    headers = await identity(client)

    # 1. Keyword rule applies automatically (swiggy -> Food & dining)
    kw = await post_sms(
        client, headers, "kw-1", amount="250.00", merchant="SWIGGY", external_reference="REF111111",
    )
    kw_tx = (await client.get(f"{TX}/{kw['transaction_id']}", headers=headers)).json()
    assert kw_tx["category"] == "Food & dining"
    assert kw_tx["needs_check"] is False

    # 2. Unknown personal UPI VPA stays Uncategorized (None)
    vpa = await post_sms(
        client, headers, "vpa-1", amount="8000.00", merchant="ramesh.k@okaxis", external_reference="REF222222",
    )
    vpa_tx = (await client.get(f"{TX}/{vpa['transaction_id']}", headers=headers)).json()
    assert vpa_tx["category"] is None

    # 3. User edits the transaction category -> teaches learned rule
    edited = await client.patch(f"{TX}/{vpa_tx['id']}", headers=headers, json={
        "version": vpa_tx["version"],
        "draft": {
            "account_id": vpa_tx["account_id"],
            "transaction_type": vpa_tx["transaction_type"],
            "amount": vpa_tx["amount"],
            "currency": vpa_tx["currency"],
            "transaction_date": vpa_tx["transaction_date"],
            "description": vpa_tx["description"],
            "category": "Housing",
        },
    })
    assert edited.status_code == 200, edited.text

    # 4. Next payment to same UPI VPA auto-applies learned category
    vpa2 = await post_sms(
        client, headers, "vpa-2", amount="8000.00", merchant="Ramesh.K@okaxis", external_reference="REF333333",
    )
    vpa2_tx = (await client.get(f"{TX}/{vpa2['transaction_id']}", headers=headers)).json()
    assert vpa2_tx["category"] == "Housing"

    # 5. Learned rule overrides keyword rule when user corrects SWIGGY -> Work meals
    override = await client.patch(f"{TX}/{kw_tx['id']}", headers=headers, json={
        "version": kw_tx["version"],
        "draft": {
            "account_id": kw_tx["account_id"],
            "transaction_type": kw_tx["transaction_type"],
            "amount": kw_tx["amount"],
            "currency": kw_tx["currency"],
            "transaction_date": kw_tx["transaction_date"],
            "description": kw_tx["description"],
            "category": "Work meals",
        },
    })
    assert override.status_code == 200, override.text

    kw2 = await post_sms(
        client, headers, "kw-2", amount="300.00", merchant="SWIGGY", external_reference="REF444444",
    )
    kw2_tx = (await client.get(f"{TX}/{kw2['transaction_id']}", headers=headers)).json()
    assert kw2_tx["category"] == "Work meals"
