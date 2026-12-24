"""Verify Gmail and Android normalization against the same synthetic cases."""

import base64
import json
from pathlib import Path

import pytest

from app.modules.ingestion.gmail_api import GmailFailure, GmailMessage, message_text
from app.modules.ingestion.gmail_parser import parse_bank_alert


FIXTURES = Path(__file__).parents[2] / "android/app/src/test/resources/ingestion_cases.json"


@pytest.mark.parametrize("case", json.loads(FIXTURES.read_text(encoding="utf-8")))
def test_synthetic_alerts(case: dict[str, str | None]) -> None:
    """Keep both source parsers aligned; unknown fields must remain unknown."""
    result = parse_bank_alert(case["body"] or "")
    if "result" in case:
        assert result.outcome == case["result"]
        assert result.facts is None
        return
    assert result.facts is not None
    facts = result.facts.model_dump(mode="json")
    assert facts["currency"] == case.get("currency", "INR")
    assert {
        "amount": facts["amount"],
        "direction": facts["direction"],
        "kind": facts["kind"],
        "merchant": facts["merchant"],
        "account": facts["account_reference"],
        "reference": facts["external_reference"],
        "timestamp": facts["timestamp"],
    } == {key: case[key] for key in (
        "amount", "direction", "kind", "merchant", "account", "reference", "timestamp"
    )}


def test_invalid_html_is_reported_without_the_original_content(monkeypatch: pytest.MonkeyPatch) -> None:
    """Do not depend on Python patch versions rejecting the same HTML syntax."""
    def reject_html(_parser: object, html: str) -> None:
        raise AssertionError(html)

    monkeypatch.setattr("app.modules.ingestion.gmail_api._VisibleText.feed", reject_html)
    body = base64.urlsafe_b64encode(b"<p>INR 250 debited in a synthetic alert</p>").decode()
    message = GmailMessage.model_validate({
        "id": "example", "internalDate": 0,
        "payload": {"mimeType": "text/html", "body": {"data": body}},
    })
    with pytest.raises(GmailFailure, match=r"^Gmail message retrieval failed\.$"):
        message_text(message)
