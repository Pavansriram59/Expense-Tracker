"""Test conservative cross-source matching on synthetic observations."""

import pytest

from app.modules.ingestion.contracts import NormalizedTransaction
from app.modules.transactions.reconciliation_rules import classify


def facts(source: str, **changes: object) -> NormalizedTransaction:
    """Build a synthetic bank observation without provider message content."""
    return NormalizedTransaction.model_validate({
        "source": source, "amount": "1200", "currency": "INR", "direction": "debit",
        "timestamp": "2026-01-10T12:00:00Z", "account_reference": "1234",
        "external_reference": "REF123456789", "merchant": "SYNTHETIC STORE",
        "parse_confidence": "0.9",
    } | changes)


@pytest.mark.parametrize(("changes", "expected"), [
    ({}, "HIGH_CONFIDENCE"),
    ({"external_reference": "ref-123456789", "merchant": None}, "HIGH_CONFIDENCE"),
    ({"timestamp": "2026-01-10T12:06:00Z"}, "POTENTIAL"),
    ({"external_reference": None}, "POTENTIAL"),
    ({"timestamp": None}, "POTENTIAL"),
    ({"merchant": "ANOTHER STORE"}, "POTENTIAL"),
    ({"account_reference": None, "external_reference": None, "merchant": None}, "INDEPENDENT"),
    ({"external_reference": "DIFFERENT123"}, "INDEPENDENT"),
    ({"account_reference": "9999"}, "INDEPENDENT"),
    ({"timestamp": "2026-01-10T13:00:00Z"}, "INDEPENDENT"),
    ({"kind": "refund"}, "INDEPENDENT"),
    ({"kind": "reversal"}, "INDEPENDENT"),
    ({"direction": "credit"}, "INDEPENDENT"),
    ({"currency": "USD"}, "INDEPENDENT"),
])
def test_classification(changes: dict[str, object], expected: str) -> None:
    """Require strong independent signals for an automatic match."""
    assert classify(facts("gmail"), facts("android_sms", **changes), 300, 1800).level == expected


def test_tolerance_is_configurable() -> None:
    """The same two timestamps can be a review-only match under tighter settings."""
    left = facts("gmail")
    right = facts("android_sms", timestamp="2026-01-10T12:04:00Z")
    assert classify(left, right, 60, 300).level == "POTENTIAL"
    assert classify(left, right, 300, 300).level == "HIGH_CONFIDENCE"
