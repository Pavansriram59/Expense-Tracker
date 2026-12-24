"""Validation of configured Cloud KMS resource names."""

import re


def valid_key_name(value: str) -> bool:
    """Accept a fully qualified CryptoKey, rather than an individual key version."""
    return re.fullmatch(
        r"projects/[a-z0-9-]+/locations/[a-z0-9-]+/keyRings/[A-Za-z0-9_-]+/cryptoKeys/[A-Za-z0-9_-]+",
        value,
    ) is not None
