"""Verify planning and reporting against the authenticated canonical ledger."""

import asyncio
import os

import pytest
from httpx import AsyncClient

from tests.test_accounts import login
from tests.test_split_ledger import CASH, receipt, setup_bill
from tests.test_transactions import CANDIDATES, TX, draft, post
from tests.test_unified_reconciliation import (
    TIME,
    alert,
    decide,
    mock_mail,
    pending,
    run_import,
    sms,
)
from tests.test_email_connections import GoogleMock, gmail, link  # noqa: F401

pytestmark = [
    pytest.mark.asyncio,
    pytest.mark.skipif(os.getenv("TEST_POSTGRES") != "1", reason="Requires PostgreSQL"),
]
BUDGETS = "/api/v1/budgets"
GOALS = "/api/v1/savings-goals"
REPORT = "/api/v1/analytics/report"


async def test_budget_progress_uses_refunds_not_settlements(client: AsyncClient) -> None:
    """A refunded personal share updates budget and analytics, not income."""
    auth, bank, bill, friend = await setup_bill(client)
    other = await login(client, "other-budget-owner")
    payload = {"month": "2026-12", "category": "Food", "limit_amount": "12", "threshold_percent": 80}
    created = await client.post(BUDGETS, headers=auth, json=payload)
    assert created.status_code == 201, created.text
    budget = created.json()
    path = f"{BUDGETS}/{budget['id']}"
    assert (budget["spent"], budget["remaining"], budget["utilization_percent"]) == ("10.01", "1.99", "83.42")
    assert budget["threshold_reached"] and not budget["overspent"]
    results = await asyncio.gather(*(client.post(BUDGETS, headers=auth, json=payload) for _ in range(2)))
    assert [response.status_code for response in results] == [409, 409]
    assert (await client.get(BUDGETS, headers=auth, params={"month": "2026-11"})).json() == []
    assert (await client.get(path, headers=other)).status_code == 404
    assert (await client.delete(path, headers=other)).status_code == 404
    updated = (await client.put(path, headers=auth, json=payload | {"limit_amount": "9"})).json()
    assert updated["overspent"] and updated["overspent_amount"] == "1.01" and updated["remaining"] == "0.00"

    event = await post(client, auth, receipt(bill, friend, bank, "3"), "collect", CASH)
    assert event.status_code == 201, event.text
    assert (await client.post(f"{CASH}/{event.json()['id']}/reverse", headers=auth)).status_code == 201
    refund = await post(client, auth, {"version": 1, "amount": "4"}, "refund", f"/api/v1/splits/{bill['id']}/refunds")
    assert refund.status_code == 201, refund.text
    adjusted = (await client.get(path, headers=auth)).json()
    assert (adjusted["spent"], adjusted["remaining"], adjusted["overspent"]) == ("8.01", "0.99", False)
    assert (await client.get(path, headers=auth)).json()["threshold_reached"]
    assert (await client.delete(path, headers=auth)).status_code == 204
    assert (await client.get(path, headers=auth)).status_code == 404


async def test_goal_crud_progress_and_contribution_replay(client: AsyncClient) -> None:
    """Contributions are idempotent, exact, owned, and not ledger entries."""
    auth = await login(client, "goals-owner")
    other = await login(client, "other-goals-owner")
    payload = {"name": "Emergency fund", "target_amount": "100.10", "target_date": "2027-05-01"}
    created = await client.post(GOALS, headers=auth, json=payload)
    assert created.status_code == 201, created.text
    path = f"{GOALS}/{created.json()['id']}"
    history = path + "/contributions"
    assert (await client.get(history, headers=other)).status_code == 404
    assert (await post(client, other, {"amount": "1"}, "foreign", history)).status_code == 404
    first, replay = await asyncio.gather(
        post(client, auth, {"amount": "30.1"}, "deposit", history),
        post(client, auth, {"amount": "30.10"}, "deposit", history),
    )
    assert first.status_code == replay.status_code == 201
    assert first.json() == replay.json()
    assert (await post(client, auth, {"amount": "31"}, "deposit", history)).status_code == 409
    assert (await post(client, auth, {"amount": "70"}, "second", history)).status_code == 201
    goal = (await client.get(path, headers=auth)).json()
    assert (goal["contributed"], goal["remaining"], goal["progress_percent"], goal["completed"]) == (
        "100.10", "0.00", "100.00", True,
    )
    assert len((await client.get(history, headers=auth)).json()) == 2
    edited = (await client.put(path, headers=auth, json=payload | {"target_date": None, "target_amount": "200"})).json()
    assert edited["remaining"] == "99.90" and not edited["completed"] and edited["target_date"] is None
    report = (await client.get(REPORT, headers=auth)).json()
    assert report["goals"] == [edited]
    assert report["income"] == report["expenses"] == "0.00"
    assert (await client.delete(path, headers=auth)).status_code == 204
    assert (await client.get(history, headers=auth)).status_code == 404


async def test_exact_threshold_and_distinct_budget_currencies(client: AsyncClient) -> None:
    """Rounded display percentages cannot trigger early or blend currencies."""
    from tests.test_transactions import account

    auth = await login(client, "threshold-owner")
    bank = await account(client, auth, "Synthetic bank", "600")
    posting = await post(client, auth, draft(bank, "EXPENSE", "199.99", category="Food"), "expense")
    assert posting.status_code == 201, posting.text
    payload = {"month": "2026-12", "category": "Food", "limit_amount": "400", "threshold_percent": 50}
    result = await client.post(BUDGETS, headers=auth, json=payload)
    assert result.status_code == 201, result.text
    budget = result.json()
    assert (budget["utilization_percent"], budget["threshold_reached"]) == ("50.00", False)
    path = f"{BUDGETS}/{budget['id']}"
    exact = (await client.put(path, headers=auth, json=payload | {"limit_amount": "199.99", "threshold_percent": 100})).json()
    assert exact["threshold_reached"] and not exact["overspent"]
    disabled = (await client.put(path, headers=auth, json=payload | {"threshold_percent": None})).json()
    assert disabled["threshold_percent"] is None and not disabled["threshold_reached"]

    assert (await client.patch("/api/v1/users/me", headers=auth, json={"base_currency": "USD"})).status_code == 200
    assert (await client.post(BUDGETS, headers=auth, json=payload)).status_code == 201
    result = await client.get(BUDGETS, headers=auth, params={"month": "2026-12"})
    assert [(row["currency"], row["spent"]) for row in result.json()] == [("INR", "199.99"), ("USD", "0.00")]
    report = (await client.get(REPORT, headers=auth, params={"date_from": "2026-12-01", "date_to": "2026-12-31"})).json()
    assert report["currency"] == "USD" and report["expenses"] == "0.00"
    assert [row["currency"] for row in report["budgets"]] == ["USD"]


async def test_report_filters_deduplicated_confirmed_payments(gmail: tuple[AsyncClient, GoogleMock]) -> None:  # noqa: F811
    """The real mock-provider adapters cannot double count a canonical transaction."""
    from uuid import uuid4

    from tests.test_email_connections import identity
    from tests.test_transactions import account

    client, google = gmail
    auth = await identity(client)
    other = await identity(client)
    bank = await account(client, auth, "Synthetic bank", "4000")
    await link(client, google, auth)
    mock_mail(google, {"paired": alert("1200"), "gmail-only": alert("100", "385602408888")})
    assert (await run_import(client, auth, str(uuid4())))["staged"] == 2
    await sms(client, auth, "paired-sms")
    assert (await run_import(client, auth, str(uuid4())))["duplicates"] == 2
    await sms(client, auth, "paired-sms")
    assert not await pending(client, auth)
    posted = (await client.get(TX, headers=auth)).json()["items"]
    assert len(posted) == 2
    for item in posted:
        response = await client.patch(f"{TX}/{item['id']}", headers=auth, json={
            "version": item["version"],
            "draft": {
                "account_id": item["account_id"],
                "transaction_type": item["transaction_type"],
                "amount": item["amount"],
                "currency": item["currency"],
                "transaction_date": item["transaction_date"],
                "description": item["description"],
                "category": "Food",
            },
        })
        assert response.status_code == 200, response.text
    for message_id, reference in (("unconfirmed", "385602409999"), ("rejected", "385602407777")):
        queued = await client.post(CANDIDATES, headers=auth, json={
            "source": "SMS", "namespace": "synthetic-device", "message_id": message_id,
            "confidence": "0.55", "facts": {
                "amount": "1200.00", "currency": "INR", "direction": "debit", "timestamp": TIME,
                "merchant": "SYNTHETIC STORE", "account_reference": "4321", "external_reference": reference,
            },
        })
        assert queued.status_code == 201, queued.text
    row = next(row for row in await pending(client, auth) if row["message_id"] == "rejected")
    assert (await decide(client, auth, row, action="REJECT")).status_code == 200
    await post(client, auth, draft(bank, "INCOME", "300", transaction_date="2026-01-31T19:30:00-05:00"), "income")
    await post(client, auth, draft(bank, "EXPENSE", "42", transaction_date="2026-01-31T18:29:59Z"), "earlier")
    voided = await post(client, auth, draft(bank, "EXPENSE", "55", transaction_date=TIME), "voided")
    assert (await client.delete(f"{TX}/{voided.json()['id']}", headers=auth)).status_code == 200
    assert (await client.get(CANDIDATES, headers=auth)).json()["items"]
    result = await client.post(BUDGETS, headers=auth, json={"month": "2026-02", "category": "Food", "limit_amount": "1000"})
    assert result.status_code == 201, result.text
    params = {"date_from": "2026-02-01", "date_to": "2026-03-01"}
    response = await client.get(REPORT, headers=auth, params=params)
    assert response.status_code == 200, response.text
    report = response.json()
    assert (report["income"], report["expenses"], report["savings"]) == ("300.00", "1300.00", "-1000.00")
    assert report["categories"] == [{"name": "Food", "amount": "1300.00"}]
    assert report["trend"] == [
        {"month": "2026-02", "income": "300.00", "expenses": "1300.00"},
        {"month": "2026-03", "income": "0.00", "expenses": "0.00"},
    ]
    assert report["budgets"][0]["spent"] == "1300.00"
    assert (await client.get(REPORT, headers=other, params=params)).json()["expenses"] == "0.00"
    params["date_from"] = "2026-02-02"
    assert (await client.get(REPORT, headers=auth, params=params)).json()["expenses"] == "0.00"
    assert (await client.get(REPORT, headers=auth, params={"date_from": "2026-02-01"})).status_code == 422


async def test_standing_total_and_category_budgets_carry_forward_and_override(client: AsyncClient) -> None:
    """Standing budgets persist into future months, total caps sum all expenses, and monthly rows override once."""
    from tests.test_transactions import account

    auth = await login(client, "standing-budget-owner")
    bank = await account(client, auth, "Standing bank", "50000")
    await post(client, auth, draft(bank, "EXPENSE", "200", category="Food", transaction_date="2026-12-10T10:00:00Z"), "dec-food")
    await post(client, auth, draft(bank, "EXPENSE", "150", category="Travel", transaction_date="2026-12-15T10:00:00Z"), "dec-travel")
    await post(client, auth, draft(bank, "EXPENSE", "500", category="Food", transaction_date="2027-01-12T10:00:00Z"), "jan-food")

    # Create standing total cap and standing Food cap in 2026-12
    total_resp = await client.post(BUDGETS, headers=auth, json={
        "month": "2026-12", "limit_amount": "1000", "is_standing": True, "is_total": True,
    })
    assert total_resp.status_code == 201, total_resp.text
    total_budget = total_resp.json()
    assert total_budget["is_standing"] and total_budget["is_total"] and total_budget["spent"] == "350.00"

    # Duplicate standing total cap rejected
    dup = await client.post(BUDGETS, headers=auth, json={
        "month": "2027-01", "limit_amount": "1500", "is_standing": True, "is_total": True,
    })
    assert dup.status_code == 409

    cat_resp = await client.post(BUDGETS, headers=auth, json={
        "month": "2026-12", "category": "Food", "limit_amount": "400", "is_standing": True,
    })
    assert cat_resp.status_code == 201, cat_resp.text

    # Carry forward into 2027-01 with 2027-01 spending
    jan = (await client.get(BUDGETS, headers=auth, params={"month": "2027-01"})).json()
    jan_by_kind = {(b["is_total"], b["category"]): b for b in jan}
    assert jan_by_kind[(True, "Total budget")]["spent"] == "500.00"
    assert jan_by_kind[(False, "Food")]["spent"] == "500.00"
    assert jan_by_kind[(False, "Food")]["overspent"] is True

    # Monthly override for Food in 2027-01 does not remove the standing budget in 2027-02
    override = await client.post(BUDGETS, headers=auth, json={
        "month": "2027-01", "category": "Food", "limit_amount": "900", "is_standing": False,
    })
    assert override.status_code == 201
    jan_after = (await client.get(BUDGETS, headers=auth, params={"month": "2027-01"})).json()
    jan_food = next(b for b in jan_after if not b["is_total"])
    assert jan_food["limit_amount"] == "900.00" and not jan_food["overspent"]

    feb = (await client.get(BUDGETS, headers=auth, params={"month": "2027-02"})).json()
    feb_food = next(b for b in feb if not b["is_total"])
    assert feb_food["limit_amount"] == "400.00" and feb_food["is_standing"]

    # Editing standing total budget updates it in place
    edited = (await client.put(f"{BUDGETS}/{total_budget['id']}", headers=auth, json={
        "month": "2026-12", "limit_amount": "1200", "is_standing": True, "is_total": True,
    })).json()
    assert edited["id"] == total_budget["id"] and edited["limit_amount"] == "1200.00"
