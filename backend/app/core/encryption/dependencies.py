"""Encryption provider composition for HTTP requests and background workers."""

from fastapi import Depends

from app.core.config import Settings, get_settings

from .aes_gcm import AESGCMProvider, parse_keyring
from .google_cloud_kms import GoogleCloudKMSProvider
from .interface import EncryptionProvider, EncryptionUnavailable


def build_encryption_provider(settings: Settings) -> EncryptionProvider:
    """Resolve the configured provider, without generating keys or falling back."""
    if settings.ENCRYPTION_PROVIDER == "aes_gcm":
        try:
            keys = parse_keyring(settings.AES_GCM_ACTIVE_KEY_ID, settings.AES_GCM_KEYS_JSON.get_secret_value())
        except ValueError:
            raise EncryptionUnavailable() from None
        return AESGCMProvider(settings.AES_GCM_ACTIVE_KEY_ID, keys)
    if settings.ENCRYPTION_PROVIDER == "google_cloud_kms":
        return GoogleCloudKMSProvider(settings.GCP_KMS_KEY_NAME)
    raise EncryptionUnavailable()


def get_encryption_provider(settings: Settings = Depends(get_settings)) -> EncryptionProvider:
    """Injection point for cloud-independent business services."""
    return build_encryption_provider(settings)
