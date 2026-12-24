"""Audit or explicitly migrate legacy Gmail ciphertext in a paused deployment."""

import argparse
import asyncio
import hmac
import logging
import re
from collections.abc import Awaitable, Callable

from anyio import to_thread
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker, create_async_engine

from app.core.config import get_settings
from app.core.encryption.aes_gcm import PREFIX as AES_PREFIX
from app.core.encryption.dependencies import build_encryption_provider
from app.core.encryption.google_cloud_kms import PREFIX
from app.core.encryption.interface import EncryptionProvider, EncryptionUnavailable
from app.modules.email_connections.models import ConnectedEmailAccount, EmailOAuthFlow

RECORDS = (
    (ConnectedEmailAccount, (("access_ciphertext", "access"), ("refresh_ciphertext", "refresh"))),
    (EmailOAuthFlow, (("code_ciphertext", "code"),)),
)

LegacyDecrypt = Callable[[bytes, str], Awaitable[str]]


def _format(value: bytes) -> str:
    if value.startswith(PREFIX.encode("ascii")):
        return "google"
    if value.startswith(AES_PREFIX.encode("ascii")):
        return "aes"
    if value.startswith((b"gcp-kms:", b"aes-gcm:")):
        return "unknown"
    return "legacy"


async def migrate_record(
    record: ConnectedEmailAccount | EmailOAuthFlow,
    fields: tuple[tuple[str, str], ...],
    legacy_decrypt: LegacyDecrypt,
    encryption: EncryptionProvider,
) -> int:
    """Prepare all replacements before changing the record, verifying each round trip."""
    updates = {}
    for column, purpose in fields:
        original = getattr(record, column)
        if original is None:
            continue
        binding = f"email:{record.provider}:{record.id}:{purpose}"
        kind = _format(original)
        if kind in {"aes", "unknown"}:
            raise EncryptionUnavailable()
        if kind == "google":
            await encryption.decrypt(original.decode("ascii"), binding=binding)
            continue
        plaintext = await legacy_decrypt(original, binding)
        ciphertext = await encryption.encrypt(plaintext, binding=binding)
        if _format(ciphertext.encode("ascii")) != "google":
            raise EncryptionUnavailable()
        verified = await encryption.decrypt(ciphertext, binding=binding)
        if not hmac.compare_digest(plaintext.encode("utf-8"), verified.encode("utf-8")):
            raise EncryptionUnavailable()
        updates[column] = ciphertext.encode("ascii")
    for column, value in updates.items():
        setattr(record, column, value)
    return len(updates)


def _aws_reader(key_arn: str) -> LegacyDecrypt:
    if not re.fullmatch(r"arn:aws(?:-us-gov|-cn)?:kms:[a-z0-9-]+:[0-9]{12}:key/[a-z0-9-]+", key_arn):
        raise EncryptionUnavailable()
    import boto3  # Optional migration workstation dependency.
    from botocore.config import Config
    from botocore.exceptions import BotoCoreError, ClientError

    for name in ("boto3", "botocore", "urllib3"):
        logging.getLogger(name).setLevel(logging.CRITICAL + 1)
    client = boto3.session.Session().client(
        "kms", region_name=key_arn.split(":")[3],
        config=Config(connect_timeout=3, read_timeout=4, retries={"total_max_attempts": 2}),
    )

    async def decrypt(ciphertext: bytes, binding: str) -> str:
        try:
            response = await to_thread.run_sync(lambda: client.decrypt(
                KeyId=key_arn, EncryptionContext={"binding": binding}, CiphertextBlob=ciphertext,
            ))
            return bytes(response["Plaintext"]).decode("utf-8")
        except (BotoCoreError, ClientError, ValueError):
            raise EncryptionUnavailable() from None

    return decrypt


async def _audit(sessions: async_sessionmaker[AsyncSession]) -> dict[str, int]:
    counts = {"legacy": 0, "google": 0, "aes": 0, "unknown": 0}
    async with sessions() as db:
        for model, fields in RECORDS:
            result = await db.stream(select(*(getattr(model, column) for column, _ in fields)))
            async for row in result:
                for value in row:
                    if value is not None:
                        counts[_format(value)] += 1
    return counts


async def _apply(
    sessions: async_sessionmaker[AsyncSession], legacy_decrypt: LegacyDecrypt,
    encryption: EncryptionProvider,
) -> None:
    migrated = 0
    for model, fields in RECORDS:
        async with sessions() as db:
            ids = (await db.scalars(select(model.id).order_by(model.id))).all()
        for record_id in ids:
            async with sessions.begin() as db:
                record = await db.get(model, record_id, with_for_update=True)
                if record is not None:
                    changed = await migrate_record(record, fields, legacy_decrypt, encryption)
                else:
                    changed = 0
            migrated += changed
            if changed:
                print(f"Committed fields: {migrated}", flush=True)


async def main(apply: bool, key_arn: str) -> None:
    """Report counts only and modify records solely in explicit apply mode."""
    settings = get_settings()
    engine = create_async_engine(settings.async_database_url, hide_parameters=True, echo=False)
    sessions = async_sessionmaker(engine, expire_on_commit=False)
    try:
        before = await _audit(sessions)
        print("Encrypted fields before:", before)
        if apply:
            if settings.ENCRYPTION_PROVIDER != "google_cloud_kms" or before["aes"] or before["unknown"]:
                raise EncryptionUnavailable()
            legacy_decrypt = await to_thread.run_sync(_aws_reader, key_arn)
            await _apply(sessions, legacy_decrypt, build_encryption_provider(settings))
            after = await _audit(sessions)
            print("Encrypted fields after:", after)
            if after["legacy"] or after["aes"] or after["unknown"]:
                raise EncryptionUnavailable()
    finally:
        await engine.dispose()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apply", action="store_true", help="Migrate a backed-up database with writers stopped.")
    parser.add_argument("--aws-key-arn", default="", help="Original AWS symmetric KMS key ARN.")
    args = parser.parse_args()
    if args.apply and not args.aws_key_arn:
        parser.error("--apply requires --aws-key-arn")
    try:
        asyncio.run(main(args.apply, args.aws_key_arn))
    except Exception:
        # Do not emit SDK or database exception bodies, which can contain credential material.
        print("Audit or migration failed. Committed records are resumable; inspect configuration.")
        raise SystemExit(1) from None
