"""Authenticated encryption via a Google-managed CryptoKey and ADC."""

import base64
import binascii
import logging
from functools import lru_cache

import google_crc32c
from anyio import to_thread
from google.api_core.exceptions import GoogleAPICallError
from google.auth.exceptions import GoogleAuthError
from google.cloud import kms_v1

from .interface import EncryptionUnavailable
from .key_name import valid_key_name

PREFIX = "gcp-kms:v1:"
MAX_BYTES = 65536
logger = logging.getLogger(__name__)


def _suppress_wire_logging() -> None:
    # Google's generated clients can log complete requests and responses at DEBUG.
    for name in ("google", "grpc", *tuple(logging.Logger.manager.loggerDict)):
        if name == "grpc" or name == "google" or name.startswith(("google.", "grpc.")):
            logging.getLogger(name).setLevel(logging.CRITICAL + 1)


@lru_cache
def _client() -> kms_v1.KeyManagementServiceClient:
    _suppress_wire_logging()
    client = kms_v1.KeyManagementServiceClient()
    _suppress_wire_logging()
    return client


class GoogleCloudKMSProvider:
    """Use the configured symmetric CryptoKey; Cloud KMS resolves key versions."""

    def __init__(self, key_name: str, *, client: kms_v1.KeyManagementServiceClient | None = None) -> None:
        if not valid_key_name(key_name):
            raise EncryptionUnavailable()
        self.key_name = key_name
        self.client = client

    def _kms(self) -> kms_v1.KeyManagementServiceClient:
        return self.client if self.client is not None else _client()

    async def encrypt(self, plaintext: str, *, binding: str = "") -> str:
        """Encrypt UTF-8 data up to the software-key limit with authenticated context."""
        payload, aad = plaintext.encode("utf-8"), binding.encode("utf-8")
        if len(payload) > MAX_BYTES or len(aad) > MAX_BYTES:
            raise EncryptionUnavailable()
        request = {
            "name": self.key_name, "plaintext": payload, "additional_authenticated_data": aad,
            "plaintext_crc32c": google_crc32c.value(payload),
            "additional_authenticated_data_crc32c": google_crc32c.value(aad),
        }
        try:
            response = await to_thread.run_sync(
                lambda: self._kms().encrypt(request=request, retry=None, timeout=10),
            )
        except (GoogleAPICallError, GoogleAuthError, OSError, ValueError) as exc:
            logger.warning("Cloud KMS encryption unavailable (%s).", type(exc).__name__)
            raise EncryptionUnavailable() from None
        if (not response.verified_plaintext_crc32c
                or (aad and not response.verified_additional_authenticated_data_crc32c)
                or not response.ciphertext
                or response.ciphertext_crc32c != google_crc32c.value(response.ciphertext)):
            raise EncryptionUnavailable()
        return PREFIX + base64.b64encode(response.ciphertext).decode("ascii")

    async def decrypt(self, ciphertext: str, *, binding: str = "") -> str:
        """Reject legacy and malformed values, then authenticate and decrypt through KMS."""
        if not ciphertext.startswith(PREFIX):
            raise EncryptionUnavailable()
        try:
            payload = base64.b64decode(ciphertext[len(PREFIX):], validate=True)
            if not payload:
                raise ValueError("Empty ciphertext")
            aad = binding.encode("utf-8")
            response = await to_thread.run_sync(lambda: self._kms().decrypt(
                request={
                    "name": self.key_name, "ciphertext": payload, "additional_authenticated_data": aad,
                    "ciphertext_crc32c": google_crc32c.value(payload),
                    "additional_authenticated_data_crc32c": google_crc32c.value(aad),
                }, retry=None, timeout=10,
            ))
            if response.plaintext_crc32c != google_crc32c.value(response.plaintext):
                raise EncryptionUnavailable()
            return response.plaintext.decode("utf-8")
        except (GoogleAPICallError, GoogleAuthError, OSError, ValueError, binascii.Error) as exc:
            logger.warning("Cloud KMS decryption unavailable (%s).", type(exc).__name__)
            raise EncryptionUnavailable() from None
