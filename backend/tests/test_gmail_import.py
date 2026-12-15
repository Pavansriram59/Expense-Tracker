"""Verify ingestion through authenticated API routes, using synthetic mailbox data."""

import base64
from datetime import UTC, datetime, timedelta
from uuid import uuid4

from httpx import AsyncClient, Request, Response
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.modules.ingestion.gmail_batches import GmailImportBatch
from tests.test_email_connections import BASE, GoogleMock, gmail as gmail_fixture, identity, link  # noqa: F401

ROOT = "/api/v1"
CANDIDATES = f"{ROOT}/transaction-candidates"
RANGE = {"date_from": "2026-02-01", "date_to": "2026-02-03"}
DELIVERED = str(int(datetime(2026, 2, 1, 14, tzinfo=UTC).timestamp() * 1000))
BANK_ALERT = "INR 250.00 debited from A/c XX4321 at SYNTHETIC MART. UPI Ref 123456789012."


def message(message_id: str, *, body: str = BANK_ALERT, html: bool = False) -> Response:
    """Generate a Gmail API response without a real account or original message."""
    content = base64.urlsafe_b64encode(body.encode()).decode().rstrip("=")
    leaf = {"mimeType": "text/html" if html else "text/plain", "body": {"data": content}}
    return Response(200, json={
        "id": message_id,
        "internalDate": DELIVERED,
        "payload": {"mimeType": "multipart/alternative", "parts": [leaf]},
    })


async def test_pagination_idempotency_and_candidate_compatibility(
    gmail: tuple[AsyncClient, GoogleMock],
) -> None:
    """Import an email-only ₹250 payment, a refund and a separate ₹800 SMS."""
    client, google = gmail
    headers, other = await identity(client), await identity(client)
    assert (await link(client, google, headers)).status_code == 200
    reads: list[str] = []

    def respond(request: Request) -> Response:
        assert request.headers["Authorization"] == "Bearer synthetic-access"
        operation = request.url.path.rsplit("/", 1)[1]
        reads.append(operation)
        if operation == "messages":
            query = request.url.params
            assert query["maxResults"] == "5"
            assert query["q"].startswith("after:1769903999 before:1770076800 ")
            if "pageToken" not in query:
                return Response(200, json={"messages": [{"id": "pay-250"}, {"id": "broken"}], "nextPageToken": "next"})
            assert query["pageToken"] == "next"
            return Response(200, json={"messages": [{"id": "pay-250"}, {"id": "refund-25"}, {"id": "ignored"}]})
        if operation == "broken":
            return message(operation, body="Amount debited from A/c XX4321 without an amount.")
        if operation == "ignored":
            return message(operation, body="OTP 123456 for your INR 250 debit. Never share.")
        if operation == "refund-25":
            return message(operation, body="<p>Refund of INR 25 credited to card XX4321.</p>", html=True)
        return message(operation)

    google.mailbox = respond
    batch_id = str(uuid4())
    first = await client.post(f"{BASE}/sync", headers=headers, json=RANGE | {"batch_id": batch_id})
    assert first.status_code == 200, first.text
    assert first.json()["status"] == "running"
    assert first.json()["staged"] == first.json()["failed"] == 1
    status_path = f"{BASE}/sync/{batch_id}"
    assert (await client.get(status_path, headers=other)).status_code == 404
    assert (await client.get(status_path, headers=headers)).json() == first.json()
    changed = await client.post(f"{BASE}/sync", headers=headers, json=RANGE | {
        "batch_id": batch_id, "date_to": "2026-02-04",
    })
    assert changed.status_code == 409
    final = await client.post(f"{BASE}/sync", headers=headers, json={"batch_id": batch_id})
    assert final.status_code == 200, final.text
    progress = final.json()
    assert progress["status"] == "completed_with_errors"
    assert tuple(progress[key] for key in ("staged", "duplicates", "skipped", "failed")) == (2, 1, 1, 1)
    assert (await client.post(f"{BASE}/sync", headers=headers, json={"batch_id": batch_id})).json() == progress
    assert reads == ["messages", "pay-250", "broken", "messages", "refund-25", "ignored"]

    # A new batch uses the same Gmail mailbox namespace and cannot duplicate the first observations.
    repeat = await client.post(f"{BASE}/sync", headers=headers, json=RANGE | {"batch_id": str(uuid4())})
    assert repeat.json()["duplicates"] == 1 and repeat.json()["staged"] == 0
    assert reads.count("pay-250") == 1

    sms = {
        "source": "SMS", "namespace": "android-sms:fixture", "message_id": "synthetic-sms",
        "confidence": "0.55", "facts": {
            "amount": "800.00", "currency": "INR", "direction": "debit",
            "account_reference": "3312", "merchant": "DEMO SHOP", "external_reference": "987654321012",
        },
    }
    saved = await client.post(CANDIDATES, headers=headers, json=sms)
    assert saved.status_code == 201, saved.text
    replay = await client.post(CANDIDATES, headers=headers, json=sms)
    assert replay.json()["id"] == saved.json()["id"]
    assert (await client.post(CANDIDATES, headers=headers, json=sms | {"body": "synthetic raw SMS"})).status_code == 422
    assert (await client.post(CANDIDATES, headers=headers, json=sms | {
        "namespace": "gmail:spoofed", "source": "GMAIL",
    })).status_code == 422

    rows = (await client.get(CANDIDATES, headers=headers)).json()["items"]
    assert len(rows) == 3
    gmail_payment = next(row for row in rows if row["message_id"] == "pay-250")
    refund = next(row for row in rows if row["message_id"] == "refund-25")
    assert gmail_payment["source"] == "GMAIL" and gmail_payment["import_batch_id"] == batch_id
    assert gmail_payment["facts"]["amount"] == "250.00"
    assert set(gmail_payment["facts"]) == set(saved.json()["facts"])
    assert gmail_payment["facts"]["timestamp"] is saved.json()["facts"]["timestamp"] is None
    assert refund["facts"]["kind"] == "refund" and refund["facts"]["direction"] == "credit"
    assert all(row["status"] == "PENDING" and row["transaction_id"] is None for row in rows)
    assert not (await client.get(CANDIDATES, headers=other)).json()["items"]
    blocked = await client.post(f"{CANDIDATES}/{refund['id']}/decisions", headers=headers, json={
        "version": 1, "action": "CONFIRM",
    })
    assert blocked.status_code == 422 and blocked.json()["code"] == "ADJUSTMENT_REVIEW_REQUIRED"
    assert not (await client.get(f"{ROOT}/transactions", headers=headers)).json()["items"]


async def test_gmail_forced_refresh_and_checkpoint_retry(
    gmail: tuple[AsyncClient, GoogleMock], db_session: AsyncSession,
) -> None:
    """A stale access token and a throttled message do not lose saved candidates."""
    client, google = gmail
    headers = await identity(client)
    assert (await link(client, google, headers)).status_code == 200
    reads: list[str] = []

    def respond(request: Request) -> Response:
        operation = request.url.path.rsplit("/", 1)[1]
        reads.append(operation)
        if request.headers["Authorization"] == "Bearer synthetic-access":
            return Response(401)
        assert request.headers["Authorization"] == "Bearer new-access"
        if operation == "messages":
            return Response(200, json={"messages": [{"id": "first"}, {"id": "throttled"}, {"id": "after"}]})
        if operation == "throttled" and reads.count(operation) == 1:
            return Response(429, headers={"Retry-After": "60"})
        return message(operation)

    google.mailbox = respond
    batch_id = str(uuid4())
    first = await client.post(f"{BASE}/sync", headers=headers, json=RANGE | {"batch_id": batch_id})
    assert first.status_code == 200, first.text
    assert first.json()["status"] == "retry_wait" and first.json()["staged"] == 1
    assert first.json()["retry_at"] is not None
    assert (await client.post(f"{BASE}/sync", headers=headers, json={"batch_id": batch_id})).json() == first.json()
    assert reads == ["messages", "messages", "first", "throttled"]
    batch = await db_session.scalar(select(GmailImportBatch))
    assert batch is not None
    batch.retry_at = datetime.now(UTC) - timedelta(seconds=1)
    await db_session.commit()
    final = await client.post(f"{BASE}/sync", headers=headers, json={"batch_id": batch_id})
    assert final.json()["status"] == "completed" and final.json()["staged"] == 3
    assert reads[-2:] == ["throttled", "after"]
    assert google.calls == ["authorization_code", "refresh_token"]


async def test_gmail_message_retry_exhaustion_continues_page(
    gmail: tuple[AsyncClient, GoogleMock], db_session: AsyncSession,
) -> None:
    """Exhaust a single failing delivery without dropping later messages."""
    client, google = gmail
    headers = await identity(client)
    assert (await link(client, google, headers)).status_code == 200

    def respond(request: Request) -> Response:
        operation = request.url.path.rsplit("/", 1)[1]
        if operation == "messages":
            return Response(200, json={"messages": [{"id": "unavailable"}, {"id": "healthy"}]})
        return Response(503) if operation == "unavailable" else message(operation)

    google.mailbox = respond
    batch_id = str(uuid4())
    for attempt in range(3):
        response = await client.post(f"{BASE}/sync", headers=headers, json={"batch_id": batch_id} | RANGE)
        assert response.status_code == 200, response.text
        if attempt < 2:
            assert response.json()["status"] == "retry_wait"
            batch = await db_session.scalar(select(GmailImportBatch).execution_options(populate_existing=True))
            assert batch is not None
            batch.retry_at = datetime.now(UTC) - timedelta(seconds=1)
            await db_session.commit()
    assert response.json()["status"] == "completed_with_errors"
    assert response.json()["failed"] == response.json()["staged"] == 1
