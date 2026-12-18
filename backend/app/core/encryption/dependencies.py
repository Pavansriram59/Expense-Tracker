"""Encryption provider composition for HTTP requests and background workers."""

from fastapi import Depends

from app.core.config import Settings, get_settings

from .google_cloud_kms import GoogleCloudKMSProvider
from .interface import EncryptionProvider, EncryptionUnavailable


def build_encryption_provider(settings: Settings) -> EncryptionProvider:
    """Select the configured production implementation."""
    if settings.ENCRYPTION_PROVIDER == "google_cloud_kms":
        return GoogleCloudKMSProvider(settings.GCP_KMS_KEY_NAME)
    raise EncryptionUnavailable()


def get_encryption_provider(settings: Settings = Depends(get_settings)) -> EncryptionProvider:
    """Injection point for cloud-independent business services."""
    return build_encryption_provider(settings)
