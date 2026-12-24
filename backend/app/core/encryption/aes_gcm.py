"""Local AES-256-GCM encryption with versioned, context-bound ciphertext."""

import base64
import json
import re
import secrets
from collections.abc import Mapping

from cryptography.exceptions import InvalidTag
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

from .interface import EncryptionUnavailable

FORMAT = "aes-gcm"
VERSION = "v1"
PREFIX = f"{FORMAT}:{VERSION}:"
NONCE_BYTES = 12
TAG_BYTES = 16
KEY_BYTES = 32


def _valid_key_id(value: str) -> bool:
    return re.fullmatch(r"[A-Za-z0-9_.-]{1,64}", value) is not None


def _unique_object(pairs: list[tuple[str, object]]) -> dict[str, object]:
    result: dict[str, object] = {}
    for key_id, value in pairs:
        if key_id in result:
            raise ValueError("AES_GCM_KEYS_JSON contains duplicate key IDs")
        result[key_id] = value
    return result


def _decode_base64(value: str) -> bytes:
    decoded = base64.b64decode(value, validate=True)
    if base64.b64encode(decoded).decode("ascii") != value:
        raise ValueError("Noncanonical Base64")
    return decoded


def parse_keyring(active_key_id: str, raw: str) -> dict[str, bytes]:
    """Validate configuration and return decoded keys, with value-free error messages."""
    try:
        entries = json.loads(raw, object_pairs_hook=_unique_object)
    except (ValueError, RecursionError):
        raise ValueError("AES_GCM_KEYS_JSON must be valid JSON with unique key IDs") from None
    if not isinstance(entries, dict) or not entries:
        raise ValueError("AES_GCM_KEYS_JSON must be a nonempty object")
    if not _valid_key_id(active_key_id) or active_key_id not in entries:
        raise ValueError("AES_GCM_ACTIVE_KEY_ID must identify a configured key")
    keys = {}
    for key_id, encoded in entries.items():
        if not _valid_key_id(key_id) or not isinstance(encoded, str):
            raise ValueError("AES_GCM_KEYS_JSON contains an invalid key entry")
        try:
            key = _decode_base64(encoded)
        except ValueError:
            raise ValueError("AES_GCM_KEYS_JSON keys must use valid standard Base64") from None
        if len(key) != KEY_BYTES:
            raise ValueError("AES_GCM_KEYS_JSON keys must decode to exactly 32 bytes")
        keys[key_id] = key
    return keys


def _associated_data(key_id: str, binding: str) -> bytes:
    # A compact UTF-8 JSON array preserves field boundaries even if binding contains delimiters.
    return json.dumps([FORMAT, VERSION, key_id, binding], ensure_ascii=False, separators=(",", ":")).encode("utf-8")


class AESGCMProvider:
    """Encrypt locally with an active AES-256 key and decrypt using retained key IDs."""

    def __init__(self, active_key_id: str, keys: Mapping[str, bytes]) -> None:
        if active_key_id not in keys or any(
            not _valid_key_id(key_id) or len(key) != KEY_BYTES for key_id, key in keys.items()
        ):
            raise EncryptionUnavailable()
        self._active_key_id = active_key_id
        self._ciphers = {key_id: AESGCM(key) for key_id, key in keys.items()}

    async def encrypt(self, plaintext: str, *, binding: str = "") -> str:
        """Produce an authenticated, ASCII ciphertext with a random 96-bit nonce."""
        key_id = self._active_key_id
        nonce = secrets.token_bytes(NONCE_BYTES)
        try:
            encrypted = self._ciphers[key_id].encrypt(
                nonce, plaintext.encode("utf-8"), _associated_data(key_id, binding),
            )
        except (ValueError, OverflowError):
            raise EncryptionUnavailable() from None
        return f"{PREFIX}{key_id}:" + base64.b64encode(nonce + encrypted).decode("ascii")

    async def decrypt(self, ciphertext: str, *, binding: str = "") -> str:
        """Authenticate the complete envelope and reject unsupported or damaged data."""
        try:
            format_name, version, key_id, encoded = ciphertext.split(":", 3)
            if format_name != FORMAT or version != VERSION or key_id not in self._ciphers:
                raise EncryptionUnavailable()
            payload = _decode_base64(encoded)
            if len(payload) < NONCE_BYTES + TAG_BYTES:
                raise EncryptionUnavailable()
            plaintext = self._ciphers[key_id].decrypt(
                payload[:NONCE_BYTES], payload[NONCE_BYTES:], _associated_data(key_id, binding),
            )
            return plaintext.decode("utf-8")
        except (InvalidTag, ValueError, OverflowError):
            raise EncryptionUnavailable() from None
