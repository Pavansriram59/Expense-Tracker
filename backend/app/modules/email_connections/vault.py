"""Encrypt OAuth values with a managed AWS KMS key and record-specific context."""

import logging
from functools import lru_cache
from typing import Any, Protocol

import boto3
from anyio import to_thread
from botocore.config import Config
from botocore.exceptions import BotoCoreError, ClientError

from .providers import ProviderUnavailable


class CredentialVault(Protocol):
    """Encryption boundary for provider credentials and transient codes."""

    async def seal(self, value: str, binding: str) -> bytes:
        """Encrypt a value for a specific record and purpose."""

    async def open(self, ciphertext: bytes, binding: str) -> str:
        """Decrypt a value for its original record and purpose."""


@lru_cache
def _client(region: str) -> Any:
    # SDK wire logs include plaintext KMS requests and responses.
    for name in ("boto3", "botocore", "urllib3"):
        logging.getLogger(name).setLevel(logging.WARNING)
    return boto3.session.Session().client(
        "kms", region_name=region,
        config=Config(connect_timeout=3, read_timeout=4, retries={"total_max_attempts": 2}),
    )


class KmsCredentialVault:
    """Use a symmetric AWS KMS key through the workload's AWS credentials."""

    def __init__(self, key_arn: str) -> None:
        self.key_arn = key_arn
        self.region = key_arn.split(":")[3]

    def _call(self, operation: str, binding: str, **kwargs: bytes) -> Any:
        try:
            return getattr(_client(self.region), operation)(
                KeyId=self.key_arn, EncryptionContext={"binding": binding}, **kwargs,
            )
        except (BotoCoreError, ClientError):
            raise ProviderUnavailable() from None

    async def seal(self, value: str, binding: str) -> bytes:
        """Encrypt through KMS without blocking the event loop."""
        payload = value.encode()
        if len(payload) > 4096:
            raise ProviderUnavailable()
        response = await to_thread.run_sync(
            lambda: self._call("encrypt", binding, Plaintext=payload),
        )
        return bytes(response["CiphertextBlob"])

    async def open(self, ciphertext: bytes, binding: str) -> str:
        """Decrypt through KMS using the same authenticated context."""
        response = await to_thread.run_sync(
            lambda: self._call("decrypt", binding, CiphertextBlob=ciphertext),
        )
        return bytes(response["Plaintext"]).decode()
