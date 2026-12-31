"""Unit and PostgreSQL integration tests for split groups."""

import os
from datetime import datetime, timezone
from decimal import Decimal
from typing import Any
from uuid import uuid4

import pytest
from httpx import AsyncClient

from app.modules.split_expenses.groups import compute_group_summary
from app.modules.split_expenses.schemas import ShareView, SplitView
from tests.test_accounts import login
from tests.test_transactions import account, draft, post

FRIENDS = "/api/v1/friends"
GROUPS = "/api/v1/split-groups"
SPLITS = "/api/v1/splits"
CASH = "/api/v1/settlements"


def _make_bill(
    *,
    currency: str = "INR",
    gross: str = "100.00",
    refunded: str = "0.00",
    personal: str = "50.00",
    friend_id: Any = None,
    share_amount: str = "50.00",
    settled: str = "0.00",
    voided: bool = False,
) -> SplitView:
    """Build a synthetic SplitView for pure status calculation tests."""
    fid = friend_id or uuid4()
    outstanding = Decimal("0.00") if voided else Decimal(share_amount) - Decimal(settled)
    return SplitView(
        id=uuid4(),
        transaction_id=uuid4(),
        group_id=uuid4(),
        description="Synthetic dinner",
        currency=currency,
        gross_amount=gross,
        refunded_amount=refunded,
        personal_amount=personal,
        strategy="EQUAL",
        version=1,
        voided=voided,
        shares=[
            ShareView(
                friend_id=fid,
                amount=share_amount,
                settled_amount=settled,
                outstanding_amount=f"{outstanding:.2f}",
            )
        ],
    )


def test_group_summary_empty_when_no_active_bills() -> None:
    """Groups without non-voided bills report empty status and null settled_at."""
    status, gross, outstanding, settled_at = compute_group_summary([], {})
    assert status == "empty"
    assert gross == {}
    assert outstanding == {}
    assert settled_at is None

    voided_only = [_make_bill(voided=True)]
    status, gross, outstanding, settled_at = compute_group_summary(voided_only, {})
    assert status == "empty"
    assert gross == {}
    assert outstanding == {}
    assert settled_at is None


def test_group_summary_active_and_settled_transitions() -> None:
    """Status switches cleanly between active and settled across currencies."""
    unpaid = _make_bill(currency="INR", gross="200.00", share_amount="100.00", settled="40.00")
    paid_usd = _make_bill(currency="USD", gross="50.00", share_amount="25.00", settled="25.00")
    t1 = datetime(2026, 12, 30, 10, 0, tzinfo=timezone.utc)
    t2 = datetime(2026, 12, 31, 12, 30, tzinfo=timezone.utc)

    status, gross, outstanding, settled_at = compute_group_summary(
        [unpaid, paid_usd], {unpaid.id: t1, paid_usd.id: t2},
    )
    assert status == "active"
    assert gross == {"INR": "200.00", "USD": "50.00"}
    assert outstanding == {"INR": "60.00", "USD": "0.00"}
    assert settled_at is None

    settled_inr = _make_bill(
        currency="INR", gross="200.00", refunded="20.00", personal="90.00", share_amount="90.00", settled="90.00",
    )
    status, gross, outstanding, settled_at = compute_group_summary(
        [settled_inr, paid_usd], {settled_inr.id: t2, paid_usd.id: t1},
    )
    assert status == "settled"
    assert gross == {"INR": "180.00", "USD": "50.00"}
    assert outstanding == {"INR": "0.00", "USD": "0.00"}
    assert settled_at == t2


pg = pytest.mark.skipif(os.getenv("TEST_POSTGRES") != "1", reason="Requires PostgreSQL")


@pytest.mark.asyncio
@pg
async def test_group_lifecycle_ownership_and_guards(client: AsyncClient) -> None:
    """Exercise group CRUD, member guards, bill assignment, settlement, and reversal."""
    auth = await login(client, "group-owner")
    other = await login(client, "group-other")
    bank = await account(client, auth, "Bank", "500")
    alice = (await client.post(FRIENDS, headers=auth, json={"name": "Alice"})).json()["id"]
    bob = (await client.post(FRIENDS, headers=auth, json={"name": "Bob"})).json()["id"]
    foreign_friend = (await client.post(FRIENDS, headers=other, json={"name": "Mallory"})).json()["id"]

    # Cross-owner friend rejected
    bad_group = await client.post(GROUPS, headers=auth, json={"name": "Bad", "member_ids": [foreign_friend]})
    assert bad_group.status_code == 404

    # Create empty group with Alice
    created = await client.post(
        GROUPS, headers=auth, json={"name": "Goa Trip", "description": "Weekend", "member_ids": [alice]},
    )
    assert created.status_code == 201, created.text
    group = created.json()
    assert group["status"] == "empty"
    assert group["member_ids"] == [alice]
    group_id = group["id"]

    # Owner isolation
    assert (await client.get(GROUPS, headers=other)).json() == []
    assert (await client.patch(f"{GROUPS}/{group_id}", headers=other, json={"version": 1, "name": "Nope"})).status_code == 404

    # Idempotent add member + edit version check
    added = await client.post(f"{GROUPS}/{group_id}/members", headers=auth, json={"friend_id": alice})
    assert added.status_code == 200
    assert added.json()["member_ids"] == [alice]
    stale = await client.patch(f"{GROUPS}/{group_id}", headers=auth, json={"version": 99, "name": "Stale"})
    assert stale.status_code == 409

    # Post expense and reject non-member Bob on grouped split
    payment = await post(client, auth, draft(bank, "EXPENSE", "100.00", category="Travel"), "trip-pay")
    assert payment.status_code == 201
    non_member_split = await client.post(SPLITS, headers=auth, json={
        "transaction_id": payment.json()["id"],
        "version": 1,
        "group_id": group_id,
        "allocation": {"strategy": "EQUAL", "members": [{"friend_id": bob}]},
    })
    assert non_member_split.status_code == 422

    # Assign Alice's split to the group -> status becomes active
    split_res = await client.post(SPLITS, headers=auth, json={
        "transaction_id": payment.json()["id"],
        "version": 1,
        "group_id": group_id,
        "allocation": {"strategy": "EQUAL", "members": [{"friend_id": alice}]},
    })
    assert split_res.status_code == 201, split_res.text
    bill = split_res.json()
    assert bill["group_id"] == group_id

    refreshed = (await client.get(GROUPS, headers=auth)).json()[0]
    assert refreshed["status"] == "active"
    assert refreshed["total_gross"] == {"INR": "100.00"}
    assert refreshed["total_outstanding"] == {"INR": "50.00"}
    assert refreshed["settled_at"] is None

    # Cannot remove Alice while she owes money in the group
    blocked = await client.delete(f"{GROUPS}/{group_id}/members/{alice}", headers=auth)
    assert blocked.status_code == 409

    # Settle Alice's share -> group becomes settled with settled_at
    settled_event = await post(client, auth, {
        "split_id": bill["id"], "friend_id": alice, "account_id": bank, "amount": "50.00",
    }, "settle-alice", CASH)
    assert settled_event.status_code == 201
    settled_group = (await client.get(GROUPS, headers=auth)).json()[0]
    assert settled_group["status"] == "settled"
    assert settled_group["total_outstanding"] == {"INR": "0.00"}
    assert settled_group["settled_at"] is not None

    # Reversing receipt reopens debt and flips group back to active
    rev = await client.post(f"{CASH}/{settled_event.json()['id']}/reverse", headers=auth)
    assert rev.status_code == 201
    reopened = (await client.get(GROUPS, headers=auth)).json()[0]
    assert reopened["status"] == "active"
    assert reopened["total_outstanding"] == {"INR": "50.00"}
    assert reopened["settled_at"] is None

    # Explicit null clears group_id on PATCH /splits/{id}
    ungrouped = await client.patch(f"{SPLITS}/{bill['id']}", headers=auth, json={
        "version": bill["version"],
        "group_id": None,
        "allocation": {"strategy": "EQUAL", "members": [{"friend_id": alice}]},
    })
    assert ungrouped.status_code == 200, ungrouped.text
    assert ungrouped.json()["group_id"] is None
    assert (await client.get(GROUPS, headers=auth)).json()[0]["status"] == "empty"

    # Now Alice can be removed and group can be archived
    removed = await client.delete(f"{GROUPS}/{group_id}/members/{alice}", headers=auth)
    assert removed.status_code == 200
    assert removed.json()["member_ids"] == []
    archived = await client.patch(f"{GROUPS}/{group_id}", headers=auth, json={"version": 1, "archived": True})
    assert archived.status_code == 200
    assert archived.json()["archived"] is True

    # Newly assigning a split to an archived group is rejected
    blocked_assign = await client.patch(f"{SPLITS}/{bill['id']}", headers=auth, json={
        "version": ungrouped.json()["version"],
        "group_id": group_id,
        "allocation": {"strategy": "EQUAL", "members": [{"friend_id": alice}]},
    })
    assert blocked_assign.status_code == 409


@pytest.mark.asyncio
@pg
async def test_omitting_group_id_on_edit_preserves_existing_group(client: AsyncClient) -> None:
    """Older clients omitting group_id on PATCH /splits/{id} do not detach a bill."""
    auth = await login(client, "group-preserve")
    bank = await account(client, auth, "Bank", "500")
    alice = (await client.post(FRIENDS, headers=auth, json={"name": "Alice"})).json()["id"]
    group_id = (await client.post(GROUPS, headers=auth, json={"name": "Flat", "member_ids": [alice]})).json()["id"]
    payment = await post(client, auth, draft(bank, "EXPENSE", "60.00", category="Bills"), "flat-pay")
    bill = (await client.post(SPLITS, headers=auth, json={
        "transaction_id": payment.json()["id"],
        "version": 1,
        "group_id": group_id,
        "allocation": {"strategy": "EQUAL", "members": [{"friend_id": alice}]},
    })).json()
    edited = await client.patch(f"{SPLITS}/{bill['id']}", headers=auth, json={
        "version": bill["version"],
        "allocation": {"strategy": "EXACT", "personal_value": "40.00", "members": [{"friend_id": alice, "value": "20.00"}]},
    })
    assert edited.status_code == 200
    assert edited.json()["group_id"] == group_id


@pytest.mark.asyncio
@pg
async def test_delete_friend_and_group_guards(client: AsyncClient) -> None:
    """Hard deletes succeed only for unused records; in-use records return 409."""
    auth = await login(client, "group-delete-owner")
    other = await login(client, "group-delete-other")
    bank = await account(client, auth, "Bank", "500")
    unused = (await client.post(FRIENDS, headers=auth, json={"name": "Unused"})).json()["id"]
    member = (await client.post(FRIENDS, headers=auth, json={"name": "Member"})).json()["id"]

    # Cross-owner delete returns 404
    assert (await client.delete(f"{FRIENDS}/{unused}", headers=other)).status_code == 404
    # Deleting unused friend succeeds
    assert (await client.delete(f"{FRIENDS}/{unused}", headers=auth)).status_code == 204
    assert all(row["id"] != unused for row in (await client.get(FRIENDS, headers=auth)).json())

    # Empty group with member blocks deleting that friend (FRIEND_IN_USE)
    empty_group_id = (await client.post(
        GROUPS, headers=auth, json={"name": "Temp Group", "member_ids": [member]},
    )).json()["id"]
    assert (await client.delete(f"{GROUPS}/{empty_group_id}", headers=other)).status_code == 404
    assert (await client.delete(f"{FRIENDS}/{member}", headers=auth)).status_code == 409

    # Deleting empty group cascades member links without deleting the friend
    assert (await client.delete(f"{GROUPS}/{empty_group_id}", headers=auth)).status_code == 204
    assert all(row["id"] != empty_group_id for row in (await client.get(GROUPS, headers=auth)).json())
    assert any(row["id"] == member for row in (await client.get(FRIENDS, headers=auth)).json())

    # Group with linked bill blocks deletion (GROUP_HAS_BILLS) and blocks friend deletion
    active_group_id = (await client.post(
        GROUPS, headers=auth, json={"name": "Trip", "member_ids": [member]},
    )).json()["id"]
    payment = await post(client, auth, draft(bank, "EXPENSE", "40.00", category="Travel"), "del-pay")
    split = await client.post(SPLITS, headers=auth, json={
        "transaction_id": payment.json()["id"],
        "version": 1,
        "group_id": active_group_id,
        "allocation": {"strategy": "EQUAL", "members": [{"friend_id": member}]},
    })
    assert split.status_code == 201
    assert (await client.delete(f"{GROUPS}/{active_group_id}", headers=auth)).status_code == 409
    assert (await client.delete(f"{FRIENDS}/{member}", headers=auth)).status_code == 409

