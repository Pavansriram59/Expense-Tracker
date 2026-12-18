"""Cloud-independent authenticated encryption contract."""

from typing import Protocol

from app.core.exceptions import AppException


class EncryptionUnavailable(AppException):
    """Fail closed without exposing cloud errors or credential material."""

    def __init__(self) -> None:
        super().__init__("Email authorization service is unavailable.", "PROVIDER_UNAVAILABLE", 503)


class EncryptionProvider(Protocol):
    """Encrypt strings and authenticate optional record-specific context."""

    async def encrypt(self, plaintext: str, *, binding: str = "") -> str:
        """Produce a provider-versioned ciphertext string."""

    async def decrypt(self, ciphertext: str, *, binding: str = "") -> str:
        """Recover plaintext only with the original authenticated context."""


def stored_text(ciphertext: bytes) -> str:
    """Read an ASCII ciphertext from the existing binary storage column."""
    try:
        return ciphertext.decode("ascii")
    except UnicodeDecodeError:
        raise EncryptionUnavailable() from None
