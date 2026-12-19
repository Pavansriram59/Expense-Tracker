"""AES-GCM encryption, selection, and rotation using generated synthetic keys."""

import base64
import json
import os
import secrets
import subprocess
import sys
from pathlib import Path
from unittest.mock import AsyncMock
from uuid import uuid4

import pytest
from pydantic import ValidationError

from app.core.config import Settings
from app.core.encryption.aes_gcm import AESGCMProvider
from app.core.encryption.dependencies import build_encryption_provider
from app.core.encryption.google_cloud_kms import GoogleCloudKMSProvider
from app.core.encryption.interface import EncryptionProvider, EncryptionUnavailable
from app.modules.email_connections.models import ConnectedEmailAccount
from scripts.migrate_aws_kms import _format, migrate_record

KEY_NAME = "projects/example-project/locations/global/keyRings/finance/cryptoKeys/tokens"


@pytest.fixture
def keys() -> dict[str, str]:
    """Generate independent 256-bit test keys without hardcoding key material."""
    return {
        key_id: base64.b64encode(secrets.token_bytes(32)).decode("ascii")
        for key_id in ("old-v1", "new-v2")
    }


def aes_settings(
    keys: dict[str, str], active: str, *, use_default: bool = False, **changes: object,
) -> Settings:
    """Construct settings with synthetic OAuth configuration and an AES keyring."""
    values = {
        "SECRET_KEY": secrets.token_hex(32),
        "GMAIL_OAUTH_ENABLED": True,
        "GOOGLE_OAUTH_CLIENT_ID": "fixture-client",
        "GOOGLE_OAUTH_CLIENT_SECRET": "fixture-secret",
        "GOOGLE_OAUTH_REDIRECT_URI": "https://api.example.test/callback",
        "GMAIL_ANGULAR_RETURN_URL": "https://web.example.test/return",
        "GMAIL_ANDROID_RETURN_URL": "https://android.example.test/return",
        "ENCRYPTION_PROVIDER": "aes_gcm",
        "GCP_KMS_KEY_NAME": "",
        "AES_GCM_ACTIVE_KEY_ID": active,
        "AES_GCM_KEYS_JSON": json.dumps(keys),
    }
    if use_default:
        del values["ENCRYPTION_PROVIDER"]
    return Settings(_env_file=None, **(values | changes))


async def test_default_provider_is_aes_gcm(keys: dict[str, str], monkeypatch: pytest.MonkeyPatch) -> None:
    """Without a provider override, the factory uses the configured AES keyring."""
    monkeypatch.delenv("ENCRYPTION_PROVIDER", raising=False)
    settings = aes_settings(keys, "old-v1", use_default=True, GCP_KMS_KEY_NAME=KEY_NAME)
    assert settings.ENCRYPTION_PROVIDER == "aes_gcm"
    provider = build_encryption_provider(settings)
    assert isinstance(provider, AESGCMProvider)
    assert await provider.decrypt(await provider.encrypt("fixture")) == "fixture"


def test_disabled_gmail_does_not_generate_keys_or_fall_back(monkeypatch: pytest.MonkeyPatch) -> None:
    """Ordinary auth can start without a keyring, but using encryption still fails closed."""
    monkeypatch.delenv("ENCRYPTION_PROVIDER", raising=False)
    settings = Settings(
        _env_file=None, GMAIL_OAUTH_ENABLED=False, GCP_KMS_KEY_NAME=KEY_NAME,
        AES_GCM_ACTIVE_KEY_ID="", AES_GCM_KEYS_JSON="",
    )
    assert settings.ENCRYPTION_PROVIDER == "aes_gcm"
    assert not settings.AES_GCM_KEYS_JSON.get_secret_value()
    with pytest.raises(EncryptionUnavailable):
        build_encryption_provider(settings)


def test_default_missing_keyring_prevents_backend_startup(tmp_path: Path) -> None:
    """The actual app import fails safely before serving enabled Gmail without provisioned keys."""
    env = os.environ.copy()
    env.pop("ENCRYPTION_PROVIDER", None)
    env.update({
        "PYTHONPATH": str(Path(__file__).resolve().parents[1]),
        "SECRET_KEY": secrets.token_hex(32),
        "DATABASE_URL": "sqlite+aiosqlite:///:memory:",
        "GMAIL_OAUTH_ENABLED": "true",
        "GMAIL_IMPORT_ENABLED": "false",
        "GMAIL_BACKGROUND_ENABLED": "false",
        "GOOGLE_OAUTH_CLIENT_ID": "fixture-client",
        "GOOGLE_OAUTH_CLIENT_SECRET": "synthetic-oauth-secret",
        "GOOGLE_OAUTH_REDIRECT_URI": "https://api.example.test/callback",
        "GMAIL_ANGULAR_RETURN_URL": "https://web.example.test/return",
        "GMAIL_ANDROID_RETURN_URL": "https://android.example.test/return",
        "GCP_KMS_KEY_NAME": KEY_NAME,
        "AES_GCM_ACTIVE_KEY_ID": "",
        "AES_GCM_KEYS_JSON": "",
    })
    result = subprocess.run(
        [sys.executable, "-c", "import app.main"],
        cwd=tmp_path, env=env, capture_output=True, text=True, timeout=30, check=False,
    )
    assert result.returncode != 0
    assert "AES_GCM_KEYS_JSON" in result.stderr
    assert env["SECRET_KEY"] not in result.stderr
    assert env["GOOGLE_OAUTH_CLIENT_SECRET"] not in result.stderr


async def test_aes_round_trip_without_cloud_credentials(
    keys: dict[str, str], monkeypatch: pytest.MonkeyPatch,
) -> None:
    """The selected AES provider works without KMS, even with unusable KMS settings."""
    def unavailable() -> None:
        raise AssertionError("Cloud KMS was contacted")

    monkeypatch.setattr("app.core.encryption.google_cloud_kms._client", unavailable)
    monkeypatch.setenv("GOOGLE_APPLICATION_CREDENTIALS", "nonexistent-test-credential.json")
    settings = aes_settings(keys, "old-v1", GCP_KMS_KEY_NAME="irrelevant")
    provider = build_encryption_provider(settings)
    envelope = await provider.encrypt("fixture: unicode \u20ac", binding="email:gmail:record:refresh")
    assert envelope.startswith("aes-gcm:v1:old-v1:")
    assert await provider.decrypt(envelope, binding="email:gmail:record:refresh") == "fixture: unicode \u20ac"
    assert await provider.decrypt(await provider.encrypt("")) == ""
    assert all(value not in repr(settings) for value in keys.values())


@pytest.mark.parametrize("case", [
    "missing", "json", "base64", "size", "active_missing", "active_unknown",
    "duplicate", "nonobject", "key_id", "value_type",
])
def test_bad_keyring_is_rejected_without_secret_disclosure(keys: dict[str, str], case: str) -> None:
    """An invalid selected keyring prevents startup without including key values in errors."""
    secret = keys["old-v1"]
    invalid = {
        "missing": "",
        "json": '{"old-v1":"' + secret,
        "base64": json.dumps({"old-v1": secret + "!"}),
        "size": json.dumps({"old-v1": base64.b64encode(secrets.token_bytes(31)).decode()}),
        "active_missing": json.dumps(keys),
        "active_unknown": json.dumps(keys),
        "duplicate": '{"old-v1":"' + secret + '","old-v1":"' + secret + '"}',
        "nonobject": json.dumps([secret]),
        "key_id": json.dumps({"bad:id": secret}),
        "value_type": json.dumps({"old-v1": [secret]}),
    }[case]
    active = "" if case == "active_missing" else "missing" if case == "active_unknown" else "old-v1"
    with pytest.raises(ValidationError) as exc:
        aes_settings(keys, active, AES_GCM_KEYS_JSON=invalid)
    assert secret not in str(exc.value)
    assert secret not in repr(exc.value.errors())


def test_kms_does_not_require_aes_keys(keys: dict[str, str]) -> None:
    """The unused AES settings do not alter Google Cloud KMS validation."""
    settings = aes_settings(
        keys, "", ENCRYPTION_PROVIDER="google_cloud_kms",
        GCP_KMS_KEY_NAME=KEY_NAME, AES_GCM_KEYS_JSON="not-json",
    )
    assert isinstance(build_encryption_provider(settings), GoogleCloudKMSProvider)


@pytest.mark.parametrize("changes", [
    {"GOOGLE_OAUTH_CLIENT_ID": ""},
    {"GMAIL_ANDROID_RETURN_URL": "http://android.example.test/return"},
])
def test_aes_selection_preserves_oauth_validation(keys: dict[str, str], changes: dict[str, str]) -> None:
    """An existing OAuth validation failure must also redact the AES keyring."""
    with pytest.raises(ValidationError) as exc:
        aes_settings(keys, "old-v1", **changes)
    assert all(key not in repr(exc.value.errors()) for key in keys.values())


@pytest.fixture
def aes(keys: dict[str, str]) -> EncryptionProvider:
    """Resolve the production AES implementation via its configured factory."""
    return build_encryption_provider(aes_settings(keys, "old-v1"))


async def test_random_nonces_and_ciphertexts(aes: EncryptionProvider) -> None:
    """Each encryption of the same value uses a fresh 12-byte nonce."""
    first, second = [await aes.encrypt("fixture", binding="record") for _ in range(2)]
    assert first != second
    first_bytes = base64.b64decode(first.rsplit(":", 1)[1], validate=True)
    second_bytes = base64.b64decode(second.rsplit(":", 1)[1], validate=True)
    assert len(first_bytes) == 12 + len("fixture") + 16
    assert first_bytes[:12] != second_bytes[:12]


@pytest.mark.parametrize("case", [
    "ciphertext", "tag", "nonce", "binding", "version", "unknown_id",
    "base64", "truncated", "cross_provider", "missing_field",
])
async def test_decrypt_rejects_modified_values(aes: EncryptionProvider, case: str) -> None:
    """Fail closed for changed authenticated data and invalid envelope formats."""
    ciphertext = await aes.encrypt("fixture", binding="record:refresh")
    prefix, payload = ciphertext.rsplit(":", 1)
    raw = bytearray(base64.b64decode(payload))
    binding = "record:refresh"
    if case in {"ciphertext", "tag", "nonce"}:
        index = {"ciphertext": 12, "tag": -1, "nonce": 0}[case]
        raw[index] ^= 1
        ciphertext = prefix + ":" + base64.b64encode(raw).decode()
    else:
        ciphertext = {
            "binding": ciphertext, "version": ciphertext.replace(":v1:", ":v2:"),
            "unknown_id": ciphertext.replace(":old-v1:", ":absent:"),
            "base64": prefix + ":!", "truncated": prefix + ":" + base64.b64encode(raw[:27]).decode(),
            "cross_provider": "gcp-kms:v1:YWJj", "missing_field": "aes-gcm:v1:old-v1",
        }[case]
        if case == "binding":
            binding = "record:access"
    with pytest.raises(EncryptionUnavailable):
        await aes.decrypt(ciphertext, binding=binding)


async def test_rotation_retains_exact_key_and_authenticates_identifier(keys: dict[str, str]) -> None:
    """Retain decrypt access during rotation; key ID is authenticated even with identical key bytes."""
    old = build_encryption_provider(aes_settings({"old-v1": keys["old-v1"]}, "old-v1"))
    previous = await old.encrypt("old fixture", binding="record")
    expanded = build_encryption_provider(aes_settings(keys, "old-v1"))
    assert await expanded.decrypt(previous, binding="record") == "old fixture"
    rotated = build_encryption_provider(aes_settings(keys, "new-v2"))
    new = await rotated.encrypt("new fixture", binding="record")
    assert new.startswith("aes-gcm:v1:new-v2:")
    assert await rotated.decrypt(previous, binding="record") == "old fixture"
    assert await rotated.decrypt(new, binding="record") == "new fixture"
    retired = build_encryption_provider(aes_settings({"new-v2": keys["new-v2"]}, "new-v2"))
    with pytest.raises(EncryptionUnavailable):
        await retired.decrypt(previous, binding="record")
    same_key = build_encryption_provider(aes_settings(keys | {"alias": keys["old-v1"]}, "old-v1"))
    with pytest.raises(EncryptionUnavailable):
        await same_key.decrypt(previous.replace(":old-v1:", ":alias:"), binding="record")


async def test_aws_maintenance_does_not_reclassify_aes_ciphertext(aes: EncryptionProvider) -> None:
    """The legacy migration must never attempt AWS decryption or replace an AES field."""
    record = ConnectedEmailAccount(id=uuid4(), provider="gmail")
    binding = f"email:gmail:{record.id}:access"
    original = (await aes.encrypt("fixture", binding=binding)).encode()
    record.access_ciphertext = original
    assert _format(original) == "aes"
    assert _format(original.replace(b":v1:", b":v2:")) == "unknown"
    legacy_decrypt = AsyncMock()
    with pytest.raises(EncryptionUnavailable):
        await migrate_record(record, (("access_ciphertext", "access"),), legacy_decrypt, aes)
    assert record.access_ciphertext == original
    legacy_decrypt.assert_not_called()
    record.access_ciphertext = b"legacy-aws"
    legacy_decrypt.return_value = "fixture"
    with pytest.raises(EncryptionUnavailable):
        await migrate_record(record, (("access_ciphertext", "access"),), legacy_decrypt, aes)
    assert record.access_ciphertext == b"legacy-aws"
