"""Cloud KMS encryption contract tests with an isolated mocked client."""

import os
from unittest.mock import AsyncMock, Mock
from uuid import uuid4

import pytest
from google.api_core.exceptions import InvalidArgument, PermissionDenied, ServiceUnavailable
from google.auth.exceptions import DefaultCredentialsError
from google.cloud import kms_v1
import google_crc32c

from app.core.encryption.google_cloud_kms import GoogleCloudKMSProvider
from app.core.encryption.interface import EncryptionUnavailable
from app.core.config import Settings
from app.modules.email_connections.models import ConnectedEmailAccount
from scripts.migrate_aws_kms import migrate_record

KEY = "projects/example-project/locations/global/keyRings/finance/cryptoKeys/tokens"


async def test_round_trip_binds_record_and_checks_integrity() -> None:
    """Use the configured key and authenticated context for both operations."""
    client = Mock()
    raw = b"synthetic-cipher"
    client.encrypt.return_value = kms_v1.EncryptResponse(
        ciphertext=raw, ciphertext_crc32c=google_crc32c.value(raw),
        verified_plaintext_crc32c=True, verified_additional_authenticated_data_crc32c=True,
    )
    client.decrypt.return_value = kms_v1.DecryptResponse(
        plaintext=b"fixture", plaintext_crc32c=google_crc32c.value(b"fixture"),
    )
    provider = GoogleCloudKMSProvider(KEY, client=client)
    encrypted = await provider.encrypt("fixture", binding="record:refresh")
    assert encrypted.startswith("gcp-kms:v1:") and "fixture" not in encrypted
    assert await provider.decrypt(encrypted, binding="record:refresh") == "fixture"
    for call in (client.encrypt.call_args, client.decrypt.call_args):
        request = call.kwargs["request"]
        assert request["name"] == KEY
        assert request["additional_authenticated_data"] == b"record:refresh"
    assert client.decrypt.call_args.kwargs["request"]["ciphertext"] == raw


@pytest.mark.parametrize("error", [DefaultCredentialsError, PermissionDenied, ServiceUnavailable])
async def test_cloud_errors_are_sanitized(error: type[Exception], caplog: pytest.LogCaptureFixture) -> None:
    """Never expose upstream error details or return unencrypted input."""
    client = Mock()
    client.encrypt.side_effect = error("private upstream information")
    provider = GoogleCloudKMSProvider(KEY, client=client)
    with pytest.raises(EncryptionUnavailable) as failure:
        await provider.encrypt("fixture", binding="record")
    assert "private" not in str(failure.value)
    assert "private upstream information" not in caplog.text
    assert failure.value.code == "PROVIDER_UNAVAILABLE"


@pytest.mark.parametrize("value", ["legacy", "gcp-kms:v2:YWJj", "gcp-kms:v1:!"])
async def test_invalid_ciphertext_never_reaches_kms(value: str) -> None:
    """Reject untagged, unknown-version, and malformed values."""
    client = Mock()
    with pytest.raises(EncryptionUnavailable):
        await GoogleCloudKMSProvider(KEY, client=client).decrypt(value, binding="record")
    client.decrypt.assert_not_called()


def test_key_configuration() -> None:
    """Reject malformed CryptoKeys and require a key when the feature is enabled."""
    from pydantic import ValidationError

    with pytest.raises(ValidationError, match="GCP_KMS_KEY_NAME"):
        Settings(ENCRYPTION_PROVIDER="google_cloud_kms", GMAIL_OAUTH_ENABLED=False,
                 GCP_KMS_KEY_NAME=KEY + "/cryptoKeyVersions/1")
    with pytest.raises(ValidationError, match="GCP_KMS_KEY_NAME"):
        Settings(
            ENCRYPTION_PROVIDER="google_cloud_kms", GMAIL_OAUTH_ENABLED=True,
            GCP_KMS_KEY_NAME="", GOOGLE_OAUTH_CLIENT_ID="fixture",
            GOOGLE_OAUTH_CLIENT_SECRET="fixture", GOOGLE_OAUTH_REDIRECT_URI="https://api.example.test/callback",
            GMAIL_ANDROID_RETURN_URL="https://android.example.test/return",
            GMAIL_ANGULAR_RETURN_URL="https://web.example.test/return",
        )


async def test_missing_adc_during_lazy_client_initialization(monkeypatch: pytest.MonkeyPatch) -> None:
    """Client construction uses ADC and its failure is sanitized."""
    factory = Mock(side_effect=DefaultCredentialsError("private credential path"))
    monkeypatch.setattr("app.core.encryption.google_cloud_kms._client", factory)
    with pytest.raises(EncryptionUnavailable):
        await GoogleCloudKMSProvider(KEY).encrypt("fixture")
    factory.assert_called_once()


async def test_size_limit_and_integrity_failure() -> None:
    """Bound UTF-8 data and discard a corrupted response."""
    client = Mock()
    provider = GoogleCloudKMSProvider(KEY, client=client)
    with pytest.raises(EncryptionUnavailable):
        await provider.encrypt("é" * 32769)
    client.encrypt.assert_not_called()
    client.encrypt.return_value = kms_v1.EncryptResponse(ciphertext=b"fixture")
    with pytest.raises(EncryptionUnavailable):
        await provider.encrypt("fixture")


@pytest.mark.parametrize("error", [InvalidArgument, PermissionDenied, ServiceUnavailable])
async def test_decrypt_cloud_rejections(error: type[Exception]) -> None:
    """A KMS authentication, context, or service failure cannot return plaintext."""
    client = Mock()
    client.decrypt.side_effect = error("private upstream information")
    with pytest.raises(EncryptionUnavailable):
        await GoogleCloudKMSProvider(KEY, client=client).decrypt("gcp-kms:v1:YWJj", binding="wrong")


async def test_corrupted_decrypt_response() -> None:
    """Reject a plaintext response that fails the RPC integrity check."""
    client = Mock()
    client.decrypt.return_value = kms_v1.DecryptResponse(plaintext=b"fixture", plaintext_crc32c=1)
    with pytest.raises(EncryptionUnavailable):
        await GoogleCloudKMSProvider(KEY, client=client).decrypt("gcp-kms:v1:YWJj")


async def test_legacy_migration_verifies_before_replacing_and_can_resume() -> None:
    """Keep all old fields until each replacement is verified; skip converted fields on retry."""
    record = ConnectedEmailAccount(id=uuid4(), provider="gmail", access_ciphertext=b"old-access")
    legacy = AsyncMock(return_value="fixture")
    provider = Mock()
    provider.encrypt = AsyncMock(return_value="gcp-kms:v1:YWJj")
    provider.decrypt = AsyncMock(return_value="wrong")
    fields = (("access_ciphertext", "access"),)
    with pytest.raises(EncryptionUnavailable):
        await migrate_record(record, fields, legacy, provider)
    assert record.access_ciphertext == b"old-access"
    provider.decrypt.return_value = "fixture"
    assert await migrate_record(record, fields, legacy, provider) == 1
    assert record.access_ciphertext == b"gcp-kms:v1:YWJj"
    legacy.reset_mock()
    assert await migrate_record(record, fields, legacy, provider) == 0
    legacy.assert_not_called()


@pytest.mark.skipif(not os.getenv("TEST_GCP_KMS_KEY_NAME"), reason="explicit live KMS opt-in required")
async def test_live_kms_round_trip() -> None:
    """Exercise ADC and an explicitly chosen key using synthetic data only."""
    provider = GoogleCloudKMSProvider(os.environ["TEST_GCP_KMS_KEY_NAME"])
    plaintext = "synthetic-integration-test"
    binding = f"test:{uuid4()}"
    ciphertext = await provider.encrypt(plaintext, binding=binding)
    assert await provider.decrypt(ciphertext, binding=binding) == plaintext
