"""Opt-in continuation of user-started Gmail batches through the existing DB session factory."""

import asyncio
import logging

import httpx
from sqlalchemy import or_, select

from app.core.config import Settings
from app.db.session import AsyncSessionLocal
from app.modules.email_connections.models import ConnectedEmailAccount
from app.modules.email_connections.providers import GoogleOAuthProvider
from app.modules.email_connections.service import EmailConnections, now
from app.modules.email_connections.vault import KmsCredentialVault

from .gmail_api import GmailApi
from .gmail_batches import GmailImportBatch, GmailImportRequest
from .gmail_import import GmailImports

logger = logging.getLogger(__name__)


async def resume_gmail_batches(settings: Settings) -> None:
    """Continue due batches, but never start or periodically poll an idle mailbox."""
    async with httpx.AsyncClient(timeout=5, follow_redirects=False, trust_env=False) as http:
        provider = GoogleOAuthProvider(
            http, settings.GOOGLE_OAUTH_CLIENT_ID, settings.GOOGLE_OAUTH_CLIENT_SECRET.get_secret_value(),
            settings.GOOGLE_OAUTH_REDIRECT_URI,
        )
        imports = GmailImports(EmailConnections(provider, KmsCredentialVault(settings.GMAIL_KMS_KEY_ARN)), GmailApi(http))
        while True:
            try:
                await _tick(imports)
            except Exception:
                logger.warning("Could not read the Gmail continuation queue.")
            await asyncio.sleep(30)


async def _tick(imports: GmailImports) -> None:
    batch = GmailImportBatch
    connection = ConnectedEmailAccount
    async with AsyncSessionLocal() as db:
        due = (await db.execute(select(batch.owner_id, batch.batch_id).join(connection, (
            (connection.user_id == batch.owner_id) & (connection.subject_digest == batch.mailbox)
            & (connection.provider == "gmail") & (connection.status == "connected")
        )).where(
            or_(batch.status == "running", (batch.status == "retry_wait") & (batch.retry_at <= now())),
        ).order_by(batch.updated_at, batch.batch_id).limit(10))).all()
    for owner, batch_id in due:
        try:
            async with AsyncSessionLocal.begin() as db:
                await imports.advance(db, owner, GmailImportRequest(batch_id=batch_id))
        except Exception:
            logger.warning("A Gmail continuation slice did not commit.")
