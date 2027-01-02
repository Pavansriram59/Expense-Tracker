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
    r"\b(?:OTP|one.time (?:password|code)|verification code"
    r"|passcode|login code|security code|auth(?:entication|orization) code|secret code"
    r"|2FA|two.factor|MPIN|TPIN|UPI PIN|ATM PIN|card PIN|CVV|CVC"
    r"|do not share (?:this|your) (?:otp|code|pin|password)"
    r"|amount due|statement ready"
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
_UPI_STOP = (
    r"(?:at|to|from|on|via|under|through|using|with|if\s+(?:you|this|not)|not\s+(?:you|done|authorized)"
    r"|please\s+(?:note|contact|call|do)|your\s+(?:upi|transaction|account|a/c)"
    r"|upi\s+ref|ref(?:erence)?|rrn|utr|avl\.?|available|call|report|to\s+report)"
)
_UPI_NAMED_VPA = re.compile(
    r"\b(?:to|from)\s*:?\s+([A-Za-z][A-Za-z0-9 &'+_-]{1,79}?)"
    r"\s*\(\s*(?:vpa\s*[:#]?\s+)?[A-Za-z0-9._-]+@[A-Za-z0-9-]+(?![A-Za-z0-9-]|\.[A-Za-z0-9])\s*\)",
    re.I,
)
_UPI_INFO = re.compile(
    r"\bupi/[A-Za-z0-9-]+/([A-Za-z][A-Za-z0-9 &'+_-]{1,79}?)(?=/|[.,;!]|$)",
    re.I,
)
_UPI_PARTY = re.compile(
    r"\b(?:(?:to|from)\s*:?\s+(?:vpa\s*[:#]?\s+)?|vpa\s*[:#]?\s+)"
    r"([A-Za-z0-9._-]+@[A-Za-z0-9-]+)(?![A-Za-z0-9-]|\.[A-Za-z0-9])"
    rf"(?:\s*\(\s*([A-Za-z][A-Za-z0-9 &'+_.-]{{0,79}}?)\s*\)"
    rf"|\s+(?:[-/:]\s+|\*+)?(?!{_UPI_STOP}\b)([A-Za-z][A-Za-z0-9 &'+_-]{{1,79}}?))?"
    rf"(?=\s+{_UPI_STOP}\b|\*+|[.,;!()]|$)",
    re.I,
)
_PARTY = re.compile(
    r"\b(?:at|to|from)\s*:?\s+([A-Z][A-Z0-9 &'+_-]{1,79}?)"
    r"(?=\s+(?:at|to|from|on|via|under|through|using|with|upi\s+ref|ref(?:erence)?|rrn|utr)\b|[.,;!()*]|$)", re.I
)
_TRAILING_RAIL = re.compile(r"\s+(?:under|via|through)\s+upi\b.*$", re.I)
_NOT_PARTY = re.compile(
    r"^(?:a/c|acct|account|card|upi|vpa|bank|your\b)|[0-9]{4}|@"
    r"|\bbank(?:\s+of\s+[a-z]+)?$|\bbank\s+(?:a/c|acct|account|card)\b"
    r"|\b(?:support\s+you|help\s+you|assist\s+you|serve\s+you|every\s+step|reach\s+out"
    r"|thank\s+you|warm\s+regards|best\s+regards|customer\s+(?:care|service|support)"
    r"|disclaimer|unsubscribe|privacy\s+policy|terms\s+(?:and|&)\s+conditions"
    r"|do\s+not\s+share|not\s+authorized|please\s+note|click\s+here)\b",
    re.I,
)
_BANK_NAME = re.compile(
    r"\b((?:HDFC|ICICI|Axis|Kotak(?:\s+Mahindra)?|State\s+Bank\s+of\s+India|SBI|PNB|Punjab\s+National"
    r"|Bank\s+of\s+Baroda|Canara|IDFC(?:\s+FIRST)?|IndusInd|Yes|Federal|RBL|Union|Bandhan"
    r"|HSBC|Citibank|Citi|Standard\s+Chartered|American\s+Express|Amex)(?:\s+Bank)?)\b",
    re.I,
)
_CREDIT_CARD = re.compile(r"\bcredit\s+card\b", re.I)
_ISO = re.compile(r"\b\d{4}-\d{2}-\d{2}[T ]\d{2}:\d{2}(?::\d{2})?(?:\.\d{1,6})?(?:Z|[+-]\d{2}:\d{2})(?!\w)", re.I)
_MERIDIEM = r"(?:\s*(AM|PM))?"
_SEP = r"(?:[T ]|\s+at\s+)"
_MONTHS_RE = (
    r"(Jan(?:uary)?|Feb(?:ruary)?|Mar(?:ch)?|Apr(?:il)?|May|Jun(?:e)?"
    r"|Jul(?:y)?|Aug(?:ust)?|Sep(?:t(?:ember)?)?|Oct(?:ober)?|Nov(?:ember)?|Dec(?:ember)?)"
)
_ISO_IST = re.compile(
    rf"\b(\d{{4}})-(\d{{2}})-(\d{{2}}){_SEP}(\d{{1,2}}):(\d{{2}})(?::(\d{{2}}))?{_MERIDIEM}(?:\s+IST)?\b", re.I
)
_IST = re.compile(
    rf"\b(\d{{2}})[/-](\d{{2}})[/-](\d{{4}}|\d{{2}}){_SEP}(\d{{1,2}}):(\d{{2}})(?::(\d{{2}}))?{_MERIDIEM}(?:\s+IST)?\b", re.I
)
_MONTH_IST = re.compile(
    rf"\b(\d{{1,2}})[\s-]+{_MONTHS_RE},?[\s-]+(\d{{4}}|\d{{2}}){_SEP}(\d{{1,2}}):(\d{{2}})(?::(\d{{2}}))?{_MERIDIEM}(?:\s+IST)?\b",
    re.I,
)
_DATE_PREFIX = r"\b(?:on|dated?)\s*:?\s*"
_DATE_ISO = re.compile(rf"{_DATE_PREFIX}(\d{{4}})-(\d{{2}})-(\d{{2}})(?!\d)", re.I)
_DATE_NUMERIC = re.compile(rf"{_DATE_PREFIX}(\d{{2}})[/-](\d{{2}})[/-](\d{{4}}|\d{{2}})(?!\d)", re.I)
_DATE_MONTH = re.compile(rf"{_DATE_PREFIX}(\d{{1,2}})[\s-]+{_MONTHS_RE},?[\s-]+(\d{{4}}|\d{{2}})(?!\d)", re.I)
_MONTH_INDEX = {
    "jan": 1, "feb": 2, "mar": 3, "apr": 4, "may": 5, "jun": 6,
    "jul": 7, "aug": 8, "sep": 9, "oct": 10, "nov": 11, "dec": 12,
}
_IST_ZONE = timezone(timedelta(hours=5, minutes=30))


@dataclass(frozen=True)
class AlertResult:
    """Classified parser output without retaining its input."""

    outcome: Literal["parsed", "skipped", "failed"]
    facts: ObservationFacts | None = None
    confidence: Decimal = Decimal(0)
    account_label: str | None = None
    is_credit_card: bool = False


def _ist_datetime(
    year: int, month: int, day: int, hour: int, minute: int, second: int, meridiem: str | None
) -> datetime:
    if year < 100:
        year += 2000
    if meridiem:
        if not 1 <= hour <= 12:
            raise ValueError("Invalid 12-hour value.")
        upper = meridiem.upper()
        if upper == "AM":
            hour = 0 if hour == 12 else hour
        elif hour != 12:
            hour += 12
    return datetime(year, month, day, hour, minute, second, tzinfo=_IST_ZONE).astimezone(UTC)


def _timestamp(alert: str) -> datetime | None:
    try:
        iso = _ISO.search(alert)
        if iso:
            return datetime.fromisoformat(iso[0].upper()).astimezone(UTC)
        iso_ist = _ISO_IST.search(alert)
        if iso_ist:
            year, month, day, hour, minute, second = (int(v or 0) for v in iso_ist.groups()[:6])
            return _ist_datetime(year, month, day, hour, minute, second, iso_ist.group(7))
        indian = _IST.search(alert)
        if indian:
            day, month, year, hour, minute, second = (int(v or 0) for v in indian.groups()[:6])
            return _ist_datetime(year, month, day, hour, minute, second, indian.group(7))
        named = _MONTH_IST.search(alert)
        if named:
            day = int(named.group(1))
            month = _MONTH_INDEX[named.group(2)[:3].lower()]
            year = int(named.group(3))
            hour, minute, second = (int(v or 0) for v in named.groups()[3:6])
            return _ist_datetime(year, month, day, hour, minute, second, named.group(7))
        date_iso = _DATE_ISO.search(alert)
        if date_iso:
            year, month, day = (int(v) for v in date_iso.groups())
            return _ist_datetime(year, month, day, 0, 0, 0, None)
        date_num = _DATE_NUMERIC.search(alert)
        if date_num:
            day, month, year = (int(v) for v in date_num.groups())
            return _ist_datetime(year, month, day, 0, 0, 0, None)
        date_mon = _DATE_MONTH.search(alert)
        if date_mon:
            day = int(date_mon.group(1))
            month = _MONTH_INDEX[date_mon.group(2)[:3].lower()]
            year = int(date_mon.group(3))
            return _ist_datetime(year, month, day, 0, 0, 0, None)
    except ValueError:
        # Invalid or local-only times remain unknown rather than becoming message receipt times.
        return None
    return None


def _clean_merchant(raw: str) -> str:
    return _TRAILING_RAIL.sub("", raw).strip(" -/:*")


def _merchant(alert: str) -> str | None:
    named_vpa = _UPI_NAMED_VPA.search(alert)
    if named_vpa:
        value = _clean_merchant(named_vpa.group(1))
        if value and not _NOT_PARTY.search(value):
            return value
    upi = _UPI_PARTY.search(alert)
    if upi:
        display = _clean_merchant(upi.group(2) or upi.group(3) or "")
        if display and not _NOT_PARTY.search(display):
            return display
        return upi.group(1).strip()
    info = _UPI_INFO.search(alert)
    if info:
        value = _clean_merchant(info.group(1))
        if value and not _NOT_PARTY.search(value):
            return value
    for match in _PARTY.finditer(alert):
        value = _clean_merchant(match[1])
        if value and not _NOT_PARTY.search(value):
            return value
    return None


def _account_label(alert: str, suffix: str | None) -> tuple[str | None, bool]:
    is_card = bool(_CREDIT_CARD.search(alert))
    if not suffix:
        return None, is_card
    bank = _BANK_NAME.search(alert)
    if bank:
        issuer = bank.group(1).strip()
        if is_card:
            issuer = re.sub(r"\s+Bank$", "", issuer, flags=re.I)
            return f"{issuer} Credit Card ••{suffix}"[:100], True
        return f"{issuer} ••{suffix}"[:100], False
    return (f"Credit Card ••{suffix}" if is_card else f"Account ••{suffix}"), is_card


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
    account_suffix = account[1][-4:] if account else None
    account_label, is_credit_card = _account_label(alert, account_suffix)
    try:
        facts = ObservationFacts(
            amount=Decimal(amount.replace(",", "")).quantize(Decimal("0.01")),
            currency=_CURRENCY.get(currency, currency), kind=kind, direction=direction,
            timestamp=_timestamp(alert), account_reference=account_suffix,
            merchant=_merchant(alert), external_reference=reference[1].upper() if reference else None,
        )
    except (ArithmeticError, ValidationError):
        return AlertResult("failed")
    confidence = Decimal("0.90") if facts.direction and facts.timestamp and facts.merchant else Decimal("0.55")
    return AlertResult("parsed", facts, confidence, account_label, is_credit_card)
