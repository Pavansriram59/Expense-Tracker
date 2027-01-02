"""Verify DELETE /api/v1/transactions resets owner data safely without touching other users."""

from httpx import AsyncClient

from tests.test_accounts import login
from tests.test_transactions import CANDIDATES, TX, account, balance, draft, post


async def test_delete_all_transactions_clears_owner_only_and_resets_balances(
    client: AsyncClient,
) -> None:
    """Deleting all clears owner postings, candidates, and splits, preserving accounts and others."""
    owner = await login(client, "clear-owner")
    other = await login(client, "other-owner")

    bank = await account(client, owner, "Owner Bank", "5000.00")
    other_bank = await account(client, other, "Other Bank", "3000.00")

    expense = await post(client, owner, draft(bank, "EXPENSE", "1200.00", category="Food"), "own-1")
    assert expense.status_code == 201, expense.text
    friend = (await client.post("/api/v1/friends", headers=owner, json={"name": "Sam"})).json()
    split = await client.post("/api/v1/splits", headers=owner, json={
        "transaction_id": expense.json()["id"],
        "version": expense.json()["version"],
        "allocation": {
            "strategy": "EXACT",
            "personal_value": "600.00",
            "members": [{"friend_id": friend["id"], "value": "600.00"}],
        },
    })
    assert split.status_code == 201, split.text

    queued = await client.post(CANDIDATES, headers=owner, json={
        "source": "SMS", "namespace": "dev", "message_id": "pending-1", "confidence": "0.55",
        "facts": {"amount": "99.00", "currency": "INR", "direction": None},
    })
    assert queued.status_code == 201, queued.text

    other_tx = await post(client, other, draft(other_bank, "EXPENSE", "500.00"), "oth-1")
    assert other_tx.status_code == 201, other_tx.text

    assert await balance(client, owner, bank) == "3800.00"
    res = await client.delete(TX, headers=owner)
    assert res.status_code == 200, res.text
    assert res.json()["deleted_transactions"] == 1
    assert res.json()["deleted_candidates"] == 2  # manual observation + pending SMS

    assert not (await client.get(TX, headers=owner)).json()["items"]
    assert not (await client.get(CANDIDATES, headers=owner)).json()["items"]
    assert not (await client.get("/api/v1/splits", headers=owner)).json()
    assert await balance(client, owner, bank) == "5000.00"

    # Other user's data is untouched
    assert len((await client.get(TX, headers=other)).json()["items"]) == 1
    assert await balance(client, other, other_bank) == "2500.00"
