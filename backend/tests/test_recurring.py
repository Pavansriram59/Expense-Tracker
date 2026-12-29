"""Test anchored recurrence and the authenticated expected-payment workflow."""

import asyncio
import os
from datetime import UTC, date, datetime, timedelta
from uuid import uuid4

import pytest
from httpx import AsyncClient

from app.modules.recurring.calendar import next_date
from tests.test_accounts import login
from tests.test_email_connections import GoogleMock, gmail as gmail_fixture, identity, link  # noqa: F401
from tests.test_transactions import CANDIDATES, TX, account, balance, draft, post
from tests.test_unified_reconciliation import TIME, alert, decide, mock_mail, pending, run_import, sms

ROOT = "/api/v1/recurring"


@pytest.mark.parametrize(("anchor", "frequency", "floor", "expected"), [
    ("2024-01-31", "MONTHLY", "2024-02-01", "2024-02-29"),
    ("2024-01-31", "MONTHLY", "2024-03-01", "2024-03-31"),
    ("2024-02-29", "YEARLY", "2025-02-01", "2025-02-28"),
    ("2024-02-29", "YEARLY", "2028-01-01", "2028-02-29"),
    ("2024-01-01", "WEEKLY", "2024-01-09", "2024-01-15"),
    ("2024-01-01", "DAILY", "2024-02-02", "2024-02-02"),
])
def test_anchored_schedule(anchor: str, frequency: str, floor: str, expected: str) -> None:
    assert next_date(date.fromisoformat(anchor), frequency, date.fromisoformat(floor)) == date.fromisoformat(expected)


@pytest.mark.skipif(os.getenv("TEST_POSTGRES") != "1", reason="Requires PostgreSQL owner locks")
@pytest.mark.asyncio
async def test_recurring_http_workflow(client: AsyncClient) -> None:
    auth, other = await login(client, "recurring"), await login(client, "recurring-other")
    bank = await account(client, auth, "Synthetic account", "500")
    today = datetime.now(UTC).date().isoformat()
    payload = {"name": "Synthetic bill", "account_id": bank, "transaction_type": "EXPENSE",
               "amount": "85", "frequency": "MONTHLY", "start_date": today, "category": "Housing"}
    created = await client.post(ROOT, headers=auth, json=payload)
    assert created.status_code == 201, created.text
    schedule = created.json()
    path = f"{ROOT}/{schedule['id']}"
    assert (await client.get(path, headers=other)).status_code == 404
    sync = await asyncio.gather(*(client.post(ROOT + "/sync", headers=auth) for _ in range(2)))
    assert sync[0].json()["upcoming"] == sync[1].json()["upcoming"]
    occurrence = next(item for item in sync[0].json()["upcoming"] if item["due_date"] == today)
    assert occurrence["status"] == "DUE" and occurrence["reminder_visible"]
    assert not (await client.get(TX, headers=auth)).json()["items"]
    item = f"{ROOT}/occurrences/{occurrence['id']}"
    assert (await client.post(item + "/dismiss", headers=other)).status_code == 404
    assert not (await client.post(item + "/dismiss", headers=auth)).json()["reminder_visible"]
    budget = await client.post("/api/v1/budgets", headers=auth,
                               json={"month": today[:7], "category": "Housing", "limit_amount": "100"})
    key = str(uuid4())
    async def record() -> dict:
        response = await client.post(item + "/confirm", headers={**auth, "Idempotency-Key": key},
                                     json={"payment_date": today})
        assert response.status_code == 200, response.text
        return response.json()
    first, replay = await asyncio.gather(record(), record())
    assert first["transaction_id"] == replay["transaction_id"]
    assert first["status"] == "PAID" and first["attempts"] == 1
    assert len((await client.get(TX, headers=auth)).json()["items"]) == 1
    progress = await client.get(f"/api/v1/budgets/{budget.json()['id']}", headers=auth)
    assert progress.json()["spent"] == "85.00"
    changed = (await client.put(path, headers=auth, json=payload | {"name": "Edited bill", "version": 1})).json()
    paused = (await client.post(path + "/state", headers=auth, json={"version": changed["version"], "status": "PAUSED"})).json()
    assert paused["status"] == "PAUSED"
    resumed = (await client.post(path + "/state", headers=auth, json={"version": paused["version"], "status": "ACTIVE"})).json()
    assert resumed["status"] == "ACTIVE"
    assert (await client.delete(path, headers=auth, params={"version": resumed["version"]})).json()["status"] == "CANCELLED"
    assert (await client.get(path + "/history", headers=auth)).json()[-1]["transaction_id"] == first["transaction_id"]


@pytest.mark.asyncio
async def test_linked_recurring_payment_rejects_incompatible_financial_edit(client: AsyncClient) -> None:
    """Do not leave an occurrence paid by a posting that no longer matches it."""
    auth = await login(client, "recurring-edit")
    bank = await account(client, auth, "Synthetic account", "500")
    today = datetime.now(UTC).date().isoformat()
    schedule = await client.post(ROOT, headers=auth, json={
        "name": "Synthetic bill", "account_id": bank, "transaction_type": "EXPENSE",
        "amount": "85", "frequency": "MONTHLY", "start_date": today,
    })
    assert schedule.status_code == 201, schedule.text
    payment = await post(client, auth, draft(
        bank, "EXPENSE", "85", transaction_date=f"{today}T12:00:00Z", description="Synthetic bill",
    ), "scheduled")
    assert payment.status_code == 201, payment.text
    path = f"{TX}/{payment.json()['id']}"

    edited = await client.patch(path, headers=auth, json={
        "version": 1, "draft": draft(bank, "EXPENSE", "95", transaction_date=f"{today}T12:00:00Z"),
    })
    assert edited.status_code == 409
    assert edited.json()["code"] == "RECURRING_PAYMENT_LOCKED"
    assert await balance(client, auth, bank) == "415.00"
    assert (await client.get(path, headers=auth)).json()["version"] == 1


@pytest.mark.skipif(os.getenv("TEST_POSTGRES") != "1", reason="Requires PostgreSQL owner locks")
@pytest.mark.asyncio
@pytest.mark.parametrize("initial", ["SMS", "GMAIL", "MANUAL"])
async def test_recurring_reconciles_late_import_without_a_second_expense(
    gmail: tuple[AsyncClient, GoogleMock], initial: str,
) -> None:
    """Earlier manual, SMS and Gmail postings are reused by late provider observations."""
    client, google = gmail
    auth = await identity(client)
    assert (await link(client, google, auth)).status_code == 200
    bank = (await client.post("/api/v1/accounts", headers=auth, json={
        "account_type": "BANK", "name": "Synthetic bank", "opening_balance": "5000",
        "account_number_suffix": "4321",
    })).json()["id"]
    terms = {"name": "SYNTHETIC STORE", "account_id": bank, "transaction_type": "EXPENSE",
             "amount": "1200", "frequency": "MONTHLY", "start_date": TIME[:10], "end_date": TIME[:10]}
    rule = (await client.post(ROOT, headers=auth, json=terms)).json()
    details = draft(bank, "EXPENSE", "1200", transaction_date=TIME, description=terms["name"])
    mock_mail(google, {"pair": alert("1200")})
    if initial == "MANUAL":
        original = await post(client, auth, details, "manual")
        assert original.status_code == 201, original.text
        assert (await post(client, auth, details, "duplicate-manual")).status_code == 409
        await sms(client, auth, "pair")
        row = (await pending(client, auth))[0]
        choices = (await client.get(f"{CANDIDATES}/{row['id']}/matches", headers=auth)).json()
        assert choices[0]["transaction_id"] == original.json()["id"]
        assert (await decide(client, auth, row, action="CONFIRM", draft=details)).status_code == 409
        assert (await decide(client, auth, row, action="DUPLICATE", transaction_id=original.json()["id"])).status_code == 200
        await run_import(client, auth, str(uuid4()))
    else:
        if initial == "SMS":
            await sms(client, auth, "pair")
        else:
            await run_import(client, auth, str(uuid4()))
        row = (await pending(client, auth))[0]
        confirmed = await decide(client, auth, row, action="CONFIRM", draft=details)
        assert confirmed.status_code == 200, confirmed.text
        if initial == "SMS":
            await run_import(client, auth, str(uuid4()))
        else:
            await sms(client, auth, "pair")
    assert not await pending(client, auth)
    history = (await client.get(f"{ROOT}/{rule['id']}/history", headers=auth)).json()
    assert len(history) == 1 and history[0]["status"] == "PAID"
    ledger = (await client.get(TX, headers=auth)).json()["items"]
    assert len(ledger) == 1 and history[0]["transaction_id"] == ledger[0]["id"]
    assert {"SMS", "GMAIL"} <= {item["source"] for item in ledger[0]["sources"]}
    assert (await client.get("/api/v1/analytics/dashboard?month=2026-02", headers=auth)).json()["expenses"] == "1200.00"


@pytest.mark.skipif(os.getenv("TEST_POSTGRES") != "1", reason="Requires PostgreSQL")
@pytest.mark.asyncio
async def test_overdue_failure_retry_and_recurring_income(client: AsyncClient) -> None:
    """A rejected confirmation remains overdue and auditable until a later retry succeeds."""
    auth = await login(client, "retry-recurring")
    bank = await account(client, auth, "Synthetic empty account")
    today = datetime.now(UTC).date()
    due = (today - timedelta(days=9)).isoformat()
    terms = {"name": "Synthetic debit", "account_id": bank, "transaction_type": "EXPENSE",
             "amount": "30", "frequency": "WEEKLY", "start_date": due, "end_date": due}
    assert (await client.post(ROOT, headers=auth, json=terms)).status_code == 201
    assert (await client.put(ROOT + "/preferences", headers=auth, json={"enabled": False, "lead_days": 1})).status_code == 200
    workspace = (await client.post(ROOT + "/sync", headers=auth)).json()
    debit = workspace["upcoming"][0]
    assert debit["status"] == "OVERDUE" and not debit["reminder_visible"]
    # Trigger a recoverable business failure via a matching pending observation.
    blocker = (await client.post(CANDIDATES, headers=auth, json={
        "source": "SMS", "namespace": "synthetic-device", "message_id": "dup-blocker",
        "confidence": "0.90", "facts": {
            "amount": "30.00", "currency": "INR", "direction": "debit", "kind": "payment",
            "merchant": "Synthetic debit", "timestamp": f"{today.isoformat()}T00:00:00Z",
        },
    })).json()
    path = f"{ROOT}/occurrences/{debit['id']}"
    payload = {"payment_date": today.isoformat()}
    headers = {**auth, "Idempotency-Key": "failed-then-paid"}
    failure = await client.post(path + "/confirm", headers=headers, json=payload)
    assert failure.json()["status"] == "OVERDUE" and failure.json()["last_error"] == "POTENTIAL_DUPLICATE"
    assert (await decide(client, auth, blocker, action="REJECT")).status_code == 200
    income = terms | {"name": "Synthetic income", "transaction_type": "INCOME", "amount": "100"}
    assert (await client.post(ROOT, headers=auth, json=income)).status_code == 201
    paycheck = next(row for row in (await client.post(ROOT + "/sync", headers=auth)).json()["upcoming"]
                    if row["transaction_type"] == "INCOME")
    receipt = await client.post(f"{ROOT}/occurrences/{paycheck['id']}/confirm",
                                headers={**auth, "Idempotency-Key": "income"}, json=payload)
    assert receipt.json()["status"] == "PAID"
    assert (await client.post(path + "/confirm", headers=headers, json=payload)).json()["status"] == "PAID"
    audit = (await client.get(path + "/attempts", headers=auth)).json()
    assert [row["outcome"] for row in audit] == ["CONFIRMED", "FAILED"]
    summary = (await client.get(f"/api/v1/analytics/dashboard?month={today.isoformat()[:7]}", headers=auth)).json()
    assert (summary["income"], summary["expenses"]) == ("100.00", "30.00")


@pytest.mark.skipif(os.getenv("TEST_POSTGRES") != "1", reason="Requires PostgreSQL")
@pytest.mark.asyncio
async def test_ambiguous_import_requires_explicit_occurrence_choice(client: AsyncClient) -> None:
    """Two indistinguishable expected dates cannot silently consume the same payment."""
    auth = await login(client, "ambiguous-recurring")
    bank = await account(client, auth, "Synthetic bank", "4000")
    terms = {"name": "SYNTHETIC STORE", "account_id": bank, "transaction_type": "EXPENSE",
             "amount": "1200", "frequency": "MONTHLY", "start_date": TIME[:10], "end_date": TIME[:10]}
    for _ in range(2):
        assert (await client.post(ROOT, headers=auth, json=terms)).status_code == 201
    observed = await sms(client, auth, "ambiguous-bill")
    details = draft(bank, "EXPENSE", "1200", transaction_date=TIME)
    assert (await decide(client, auth, observed, action="CONFIRM", draft=details)).status_code == 409
    choices = (await client.get(f"{CANDIDATES}/{observed['id']}/matches", headers=auth)).json()
    assert len(choices) == 2 and all(row["transaction_id"] is None for row in choices)
    resolved = await decide(client, auth, observed, action="CONFIRM", occurrence_id=choices[0]["occurrence_id"], draft=details)
    assert resolved.status_code == 200, resolved.text
    remaining = (await client.get(ROOT + "/upcoming", headers=auth)).json()
    assert [row["id"] for row in remaining] == [choices[1]["occurrence_id"]]
    assert len((await client.get(TX, headers=auth)).json()["items"]) == 1
