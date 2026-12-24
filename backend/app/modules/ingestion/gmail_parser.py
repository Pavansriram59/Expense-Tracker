"""Conservative parsing of supported English-language financial alerts."""

import re
from dataclasses import dataclass
from datetime import UTC, datetime, timedelta, timezone
from decimal import Decimal
from typing import Literal

from pydantic import ValidationError

from .contracts import ObservationFacts

MAX_ALERT = 12_000
_LIMIT = re.compile(r"\b(?:avl\.?|available|remaining|closing|current)\s+(?:bal(?:ance)?|limit)\b", re.I)
_SKIP = re.compile(
    r"\b(?:OTP|one.time (?:password|code)|verification code|amount due|statement ready"
    r"|declined|unsuccessful|failed|not (?:debited|credited)|pending"
    r"|(?:refund|reversal) (?:requested|initiated|scheduled)|will be (?:debited|credited|refunded)"
    r"|forwarded message|original message)\b", re.I
)
_DEBIT = re.compile(r"\b(?:debited|charged|spent|withdrawn|paid)\b", re.I)
_CREDIT = re.compile(r"\b(?:credited|deposited|received)\b", re.I)
_REFUND = re.compile(r"\brefund(?:ed)?\b", re.I)
_REVERSAL = re.compile(r"\b(?:reversal|reversed)\b", re.I)
_MONEY = re.compile(r"(?<!\w)(INR|Rs\.?|₹|USD|EUR|GBP|€|£)\s*([0-9][0-9,]*(?:\.[0-9]+)?)(?![\w,])", re.I)
_AMOUNT = re.compile(r"(?:\d+|\d{1,3}(?:,\d{3})+|\d{1,2}(?:,\d{2})+,\d{3})(?:\.\d{1,2})?")
_CURRENCY = {"RS": "INR", "₹": "INR", "€": "EUR", "£": "GBP"}
_ACCOUNT = re.compile(
    r"\b(?:a/c|acct\.?|account|card)\s*(?:no\.?|number|ending(?:\s+in)?|[:#])?\s*"
    r"(?:[X*•-]\s*)*(\d{4,19})(?!\d)", re.I
)
_REF = re.compile(
    r"\b(?:ref(?:erence)?|rrn|utr|txn(?:\s+id)?|transaction\s+id)"
    r"\s*(?:no\.?|number|id)?\s*[:#]?\s*([A-Z0-9][A-Z0-9-]{4,39})\b", re.I
)
_PARTY = re.compile(
    r"\b(?:at|to|from)\s+([A-Z][A-Z0-9 &'+_-]{1,79}?)"
    r"(?=\s+(?:at|to|from|on|via|using|with|upi\s+ref|ref(?:erence)?|rrn|utr)\b|[.,;!]|$)", re.I
)
_NOT_PARTY = re.compile(r"^(?:a/c|acct|account|card|upi|vpa|bank)\b|[0-9]{4}|@", re.I)
_ISO = re.compile(r"\b\d{4}-\d{2}-\d{2}[T ]\d{2}:\d{2}(?::\d{2})?(?:Z|[+-]\d{2}:\d{2})(?!\w)", re.I)
_IST = re.compile(r"\b(\d{2})[/-](\d{2})[/-](\d{4})[ T](\d{2}):(\d{2})(?::(\d{2}))?\s+IST\b", re.I)


@dataclass(frozen=True)
class AlertResult:
    """Classified parser output without retaining its input."""

    outcome: Literal["parsed", "skipped", "failed"]
    facts: ObservationFacts | None = None
    confidence: Decimal = Decimal(0)


def _timestamp(alert: str) -> datetime | None:
    iso, indian = _ISO.search(alert), _IST.search(alert)
    try:
        if iso:
            return datetime.fromisoformat(iso[0].upper()).astimezone(UTC)
        if indian:
            day, month, year, hour, minute, second = (int(value or 0) for value in indian.groups())
            ist = timezone(timedelta(hours=5, minutes=30))
            return datetime(year, month, day, hour, minute, second, tzinfo=ist).astimezone(UTC)
    except ValueError:
        # Invalid or local-only times remain unknown rather than becoming message receipt times.
        return None
    return None


def _merchant(alert: str) -> str | None:
    for match in _PARTY.finditer(alert):
        value = match[1].strip()
        if not _NOT_PARTY.search(value):
            return value
    return None


def _classification(alert: str) -> tuple[Literal["payment", "refund", "reversal"], Literal["debit", "credit"] | None] | None:
    debit, credit = bool(_DEBIT.search(alert)), bool(_CREDIT.search(alert))
    if _REVERSAL.search(alert) and (debit or credit or re.search(r"\breversed\b", alert, re.I)):
        # "Debit reversed" describes the original leg, not the direction of this observation.
        return "reversal", "credit" if credit and not debit else None
    if _REFUND.search(alert) and (credit or debit or re.search(r"\brefunded\b", alert, re.I)):
        return "refund", "credit" if credit and not debit else "debit" if debit and not credit else None
    if not debit and not credit:
        return None
    return "payment", "debit" if debit and not credit else "credit" if credit and not debit else None


def parse_bank_alert(body: str) -> AlertResult:
    """Extract one financial movement; skip unsupported or unsafe-to-interpret content."""
    if len(body) > MAX_ALERT:
        return AlertResult("failed")
    alert = " ".join(body.split())
    if _SKIP.search(alert):
        return AlertResult("skipped")
    alert = _LIMIT.split(alert, maxsplit=1)[0]
    classification = _classification(alert)
    if classification is None:
        return AlertResult("skipped")
    matches = list(_MONEY.finditer(alert))
    if len(matches) != 1 or not _AMOUNT.fullmatch(matches[0][2]):
        return AlertResult("failed")
    currency, amount = matches[0].groups()
    currency = currency.rstrip(".").upper()
    account, reference = _ACCOUNT.search(alert), _REF.search(alert)
    kind, direction = classification
    try:
        facts = ObservationFacts(
            amount=Decimal(amount.replace(",", "")).quantize(Decimal("0.01")),
            currency=_CURRENCY.get(currency, currency), kind=kind, direction=direction,
            timestamp=_timestamp(alert), account_reference=account[1][-4:] if account else None,
            merchant=_merchant(alert), external_reference=reference[1].upper() if reference else None,
        )
    except (ArithmeticError, ValidationError):
        return AlertResult("failed")
    confidence = Decimal("0.90") if facts.direction and facts.timestamp and facts.merchant else Decimal("0.55")
    return AlertResult("parsed", facts, confidence)
