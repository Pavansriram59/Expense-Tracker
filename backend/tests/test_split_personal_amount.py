"""Verify TransactionView exposes personal_amount only for split transactions."""

from httpx import AsyncClient

from tests.test_accounts import login
from tests.test_transactions import TX, account, draft, post


async def test_transaction_view_exposes_personal_amount_only_when_split(
    client: AsyncClient,
) -> None:
    """Non-split postings return null personal_amount; split postings return exact share."""
    auth = await login(client, "split-share-owner")
    bank = await account(client, auth, "Primary Bank", "5000.00")

    regular = await post(
        client, auth, draft(bank, "EXPENSE", "120.00", category="Food", description="Coffee"), "reg-1",
    )
    assert regular.status_code == 201, regular.text
    assert regular.json()["personal_amount"] is None

    dinner = await post(
        client, auth, draft(bank, "EXPENSE", "2000.00", category="Food", description="Dinner"), "spl-1",
    )
    assert dinner.status_code == 201, dinner.text
    dinner_id = dinner.json()["id"]

    friend = await client.post("/api/v1/friends", headers=auth, json={"name": "Alex"})
    assert friend.status_code == 201, friend.text
    friend_id = friend.json()["id"]

    split = await client.post(
        "/api/v1/splits",
        headers=auth,
        json={
            "transaction_id": dinner_id,
            "version": dinner.json()["version"],
            "allocation": {
                "strategy": "EXACT",
                "personal_value": "500.00",
                "members": [{"friend_id": friend_id, "value": "1500.00"}],
            },
        },
    )
    assert split.status_code == 201, split.text
    split_id = split.json()["id"]
    assert split.json()["personal_amount"] == "500.00"

    # GET /transactions list
    items = (await client.get(TX, headers=auth)).json()["items"]
    by_id = {item["id"]: item for item in items}
    assert by_id[regular.json()["id"]]["personal_amount"] is None
    assert by_id[dinner_id]["amount"] == "2000.00"
    assert by_id[dinner_id]["personal_amount"] == "500.00"

    # GET /transactions/{id} detail
    detail = (await client.get(f"{TX}/{dinner_id}", headers=auth)).json()
    assert detail["amount"] == "2000.00"
    assert detail["personal_amount"] == "500.00"

    # After a split refund changes personal_amount, GET reflects the updated share
    refund = await client.post(
        f"/api/v1/splits/{split_id}/refunds",
        headers={**auth, "Idempotency-Key": "refund-1"},
        json={"version": split.json()["version"], "amount": "200.00"},
    )
    assert refund.status_code == 201, refund.text
    splits = (await client.get("/api/v1/splits", headers=auth)).json()
    updated_split = next(item for item in splits if item["id"] == split_id)
    updated_share = updated_split["personal_amount"]
    assert updated_share != "500.00"

    after_refund = (await client.get(f"{TX}/{dinner_id}", headers=auth)).json()
    assert after_refund["amount"] == "2000.00"
    assert after_refund["personal_amount"] == updated_share
