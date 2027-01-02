"""Verify ingestion through authenticated API routes, using synthetic mailbox data."""

import asyncio
import base64
import os
from datetime import UTC, datetime, timedelta
from uuid import uuid4

import pytest
from httpx import AsyncClient, Request, Response
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.modules.ingestion.gmail_batches import GmailHistoryCheckpoint, GmailImportBatch
from tests.test_email_connections import BASE, GoogleMock, gmail as gmail_fixture, identity, link  # noqa: F401

ROOT = "/api/v1"
CANDIDATES = f"{ROOT}/transaction-candidates"
RANGE = {"date_from": "2026-02-01", "date_to": "2026-02-03"}
DELIVERED = str(int(datetime(2026, 2, 1, 14, tzinfo=UTC).timestamp() * 1000))
BANK_ALERT = "INR 250.00 debited from A/c XX4321 at SYNTHETIC MART. UPI Ref 123456789012."


async def test_incremental_sync_bootstraps_and_commits_history_only_after_final_slice(
    gmail: tuple[AsyncClient, GoogleMock],
) -> None:
    """Bootstrap scans and catches up arrivals, then a new batch resumes at the committed ID."""
    client, google = gmail
    auth = await identity(client)
    assert (await link(client, google, auth)).status_code == 200
    starts: list[str] = []

    def respond(request: Request) -> Response:
        operation = request.url.path.rsplit("/", 1)[1]
        if operation == "profile":
            return Response(200, json={"historyId": "100"})
        if operation == "messages":
            return Response(200, json={})
        if operation == "history":
            start = request.url.params["startHistoryId"]
            starts.append(start)
            if start == "100":
                return Response(200, json={"historyId": "102", "history": [
                    {"messagesAdded": [{"message": {"id": "during-bootstrap"}}]},
                ]})
            assert start == "102"
            return Response(200, json={"historyId": "103"})
        return message(operation)

    google.mailbox = respond
    initial = {"batch_id": str(uuid4()), "mode": "incremental"}
    status = await client.post(f"{BASE}/sync", headers=auth, json=initial)
    assert status.status_code == 200, status.text
    assert status.json()["status"] == "running"
    competing = {"batch_id": str(uuid4()), "mode": "incremental"}
    finished = await client.post(f"{BASE}/sync", headers=auth, json=competing)
    assert finished.json()["batch_id"] == initial["batch_id"]
    assert finished.json()["status"] == "completed" and finished.json()["staged"] == 1
    assert (await client.post(f"{BASE}/sync", headers=auth, json=competing)).json() == finished.json()
    assert (await client.get(f"{BASE}/status", headers=auth)).json()["last_successful_sync_at"]
    next_result = await client.post(f"{BASE}/sync", headers=auth, json={
        "batch_id": str(uuid4()), "mode": "incremental",
    })
    assert next_result.json()["status"] == "completed"
    assert starts == ["100", "102"]


async def test_expired_history_recovery_preserves_cursor_during_retry(
    gmail: tuple[AsyncClient, GoogleMock], db_session: AsyncSession,
) -> None:
    """A failed catch-up slice must retain the prior checkpoint and durable staged data."""
    client, google = gmail
    auth = await identity(client)
    assert (await link(client, google, auth)).status_code == 200
    watermark = "100"
    fetched: list[str] = []

    def respond(request: Request) -> Response:
        operation = request.url.path.rsplit("/", 1)[1]
        if operation == "profile":
            return Response(200, json={"historyId": watermark})
        if operation == "messages":
            return Response(200, json={})
        if operation == "history":
            start = request.url.params["startHistoryId"]
            if watermark == "100":
                return Response(200, json={"historyId": "101"})
            if start == "101":
                return Response(404)
            assert start == "200"
            return Response(200, json={"historyId": "205", "history": [{"messagesAdded": [
                {"message": {"id": "saved"}}, {"message": {"id": "throttled"}},
            ]}]})
        fetched.append(operation)
        return Response(429) if operation == "throttled" and fetched.count(operation) == 1 else message(operation)

    google.mailbox = respond
    first = str(uuid4())
    await client.post(f"{BASE}/sync", headers=auth, json={"batch_id": first, "mode": "incremental"})
    assert (await client.post(f"{BASE}/sync", headers=auth, json={"batch_id": first})).json()["status"] == "completed"
    watermark = "200"
    second = str(uuid4())
    request = {"batch_id": second, "mode": "incremental"}
    assert (await client.post(f"{BASE}/sync", headers=auth, json=request)).json()["stage"] == "recovery"
    assert (await client.post(f"{BASE}/sync", headers=auth, json=request)).json()["stage"] == "history"
    waiting = (await client.post(f"{BASE}/sync", headers=auth, json=request)).json()
    assert waiting["status"] == "retry_wait" and waiting["staged"] == 1
    checkpoint = await db_session.scalar(select(GmailHistoryCheckpoint))
    assert checkpoint is not None and checkpoint.history_id == "101"
    batch = await db_session.scalar(select(GmailImportBatch).where(GmailImportBatch.batch_id == second))
    assert batch is not None
    batch.retry_at = datetime.now(UTC) - timedelta(seconds=1)
    await db_session.commit()
    done = (await client.post(f"{BASE}/sync", headers=auth, json=request)).json()
    assert done["status"] == "completed" and done["staged"] == 2 and done["coverage_gap"]
    await db_session.refresh(checkpoint)
    assert checkpoint.history_id == "205" and fetched == ["saved", "throttled", "throttled"]


@pytest.mark.skipif(os.getenv("TEST_POSTGRES") != "1", reason="requires the PostgreSQL owner lock")
async def test_same_incremental_batch_concurrent_replay_reads_mail_once(gmail: tuple[AsyncClient, GoogleMock]) -> None:
    """Concurrent delivery of the same final slice cannot fetch or stage a second observation."""
    client, google = gmail
    auth = await identity(client)
    assert (await link(client, google, auth)).status_code == 200
    reads: list[str] = []

    def respond(request: Request) -> Response:
        operation = request.url.path.rsplit("/", 1)[1]
        reads.append(operation)
        if operation == "profile":
            return Response(200, json={"historyId": "10"})
        if operation == "messages":
            return Response(200, json={})
        if operation == "history":
            return Response(200, json={"historyId": "11", "history": [
                {"messagesAdded": [{"message": {"id": "one-payment"}}]},
            ]})
        return message(operation)

    google.mailbox = respond
    request = {"mode": "incremental", "batch_id": str(uuid4())}
    await client.post(f"{BASE}/sync", headers=auth, json=request)
    replies = await asyncio.gather(*(client.post(f"{BASE}/sync", headers=auth, json=request) for _ in range(2)))
    assert [reply.status_code for reply in replies] == [200, 200]
    assert replies[0].json() == replies[1].json()
    assert reads == ["profile", "messages", "history", "one-payment"]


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
            assert query["q"].startswith("after:1769884199 before:1770057000 ")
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


async def test_large_gmail_outage_body_does_not_discard_retry_checkpoint(
    gmail: tuple[AsyncClient, GoogleMock], db_session: AsyncSession,
) -> None:
    """A provider outage can return HTML larger than the success payload budget."""
    client, google = gmail
    headers = await identity(client)
    assert (await link(client, google, headers)).status_code == 200
    reads: list[str] = []

    def respond(request: Request) -> Response:
        operation = request.url.path.rsplit("/", 1)[1]
        reads.append(operation)
        if operation == "messages":
            return Response(200, json={"messages": [{"id": "saved"}, {"id": "retry"}]})
        if operation == "retry" and reads.count(operation) == 1:
            return Response(503, content=b" " * (600 * 1024), headers={"Retry-After": "60"})
        return message(operation)

    google.mailbox = respond
    key = {"batch_id": str(uuid4())}
    first = await client.post(f"{BASE}/sync", headers=headers, json=RANGE | key)
    assert first.status_code == 200
    assert (first.json()["status"], first.json()["staged"]) == ("retry_wait", 1)
    batch = await db_session.scalar(select(GmailImportBatch))
    assert batch is not None
    batch.retry_at = datetime.now(UTC) - timedelta(seconds=1)
    await db_session.commit()
    final = await client.post(f"{BASE}/sync", headers=headers, json=key)
    assert (final.json()["status"], final.json()["staged"]) == ("completed", 2)
    assert reads == ["messages", "saved", "retry", "retry"]


async def test_gmail_sync_creates_unique_accounts_and_uses_upi_payee_name(
    gmail: tuple[AsyncClient, GoogleMock],
) -> None:
    """Create one zero-balance account per suffix/currency and avoid bank sender names."""
    client, google = gmail
    headers = await identity(client)
    assert (await link(client, google, headers)).status_code == 200

    def respond(request: Request) -> Response:
        operation = request.url.path.rsplit("/", 1)[1]
        if operation == "messages":
            return Response(200, json={"messages": [{"id": "upi-1"}, {"id": "upi-2"}, {"id": "card-1"}]})
        if operation == "upi-1":
            return message(operation, body=(
                "Rs. 272.00 debited from HDFC Bank account **4321 to VPA demo.shop@okaxis DEMO SHOP on 29-12-26."
            ))
        if operation == "upi-2":
            return message(operation, body=(
                "Rs. 1593.00 debited from HDFC Bank account **4321 to VPA billing@icici on 29-12-26."
            ))
        return message(operation, body=(
            "INR 1,200.45 charged to your HDFC Bank credit card ending 0912 at SAMPLE BOOKS."
        ))

    google.mailbox = respond
    batch = await client.post(f"{BASE}/sync", headers=headers, json=RANGE | {"batch_id": str(uuid4())})
    assert batch.status_code == 200, batch.text
    assert batch.json()["status"] == "completed" and batch.json()["staged"] == 3

    accounts = (await client.get(f"{ROOT}/accounts", headers=headers)).json()
    assert len(accounts) == 2
    by_suffix = {row["account_number_suffix"]: row for row in accounts}
    assert by_suffix["4321"]["account_type"] == "BANK"
    assert by_suffix["4321"]["name"] == "HDFC Bank ••4321"
    assert by_suffix["4321"]["opening_balance"] == "0.00"
    assert by_suffix["0912"]["account_type"] == "CREDIT_CARD"
    assert by_suffix["0912"]["name"] == "HDFC Credit Card ••0912"

    # Re-running sync with the same suffixes must not duplicate accounts.
    repeat = await client.post(f"{BASE}/sync", headers=headers, json=RANGE | {"batch_id": str(uuid4())})
    assert repeat.status_code == 200 and repeat.json()["duplicates"] == 3
    assert len((await client.get(f"{ROOT}/accounts", headers=headers)).json()) == 2

    candidates = (await client.get(CANDIDATES, headers=headers)).json()["items"]
    assert {row["message_id"]: row["facts"]["merchant"] for row in candidates} == {
        "card-1": "SAMPLE BOOKS",
    }
    posted = (await client.get(f"{ROOT}/transactions", headers=headers)).json()["items"]
    assert {row["description"]: row["transaction_date"] for row in posted} == {
        "DEMO SHOP": "2026-12-28T18:30:00Z",
        "billing@icici": "2026-12-28T18:30:00Z",
    }
