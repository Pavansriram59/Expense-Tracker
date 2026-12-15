"""Deterministic, explainable comparisons of normalized bank observations."""

import re
from dataclasses import dataclass
from typing import Literal

from app.modules.ingestion.contracts import NormalizedTransaction

MatchLevel = Literal["HIGH_CONFIDENCE", "POTENTIAL", "INDEPENDENT"]
IMPORT_SOURCES = {"gmail", "android_sms"}


@dataclass(frozen=True)
class Match:
    """Classification and stable, non-sensitive reason codes."""

    level: MatchLevel
    reasons: tuple[str, ...]


def _normalize(value: str | None) -> str:
    return re.sub(r"[\W_]+", "", (value or "").casefold())


def classify(
    left: NormalizedTransaction, right: NormalizedTransaction, high_seconds: int, review_seconds: int,
) -> Match:
    """Compare immutable source facts. Unknown hints are not treated as equal."""
    if {left.source, right.source} != IMPORT_SOURCES or left.kind != "payment" or right.kind != "payment":
        return Match("INDEPENDENT", ("NOT_CROSS_SOURCE_PAYMENT",))
    if left.direction is None or (left.amount, left.currency, left.direction) != (
        right.amount, right.currency, right.direction,
    ):
        return Match("INDEPENDENT", ("PAYMENT_FACTS_DIFFER",))
    left_ref, right_ref = _normalize(left.external_reference), _normalize(right.external_reference)
    left_account, right_account = _normalize(left.account_reference), _normalize(right.account_reference)
    if (left_ref and right_ref and left_ref != right_ref) or (
        left_account and right_account and left_account != right_account
    ):
        return Match("INDEPENDENT", ("IDENTIFIERS_CONFLICT",))
    seconds = (
        abs((left.timestamp - right.timestamp).total_seconds())
        if left.timestamp and right.timestamp else None
    )
    if seconds is not None and seconds > review_seconds:
        return Match("INDEPENDENT", ("OUTSIDE_TIME_WINDOW",))
    reference = bool(left_ref and left_ref == right_ref)
    account = bool(left_account and left_account == right_account)
    if not reference and not (account and seconds is not None):
        return Match("INDEPENDENT", ("INSUFFICIENT_EVIDENCE",))
    left_merchant, right_merchant = _normalize(left.merchant), _normalize(right.merchant)
    merchant_conflict = bool(left_merchant and right_merchant and left_merchant != right_merchant)
    close = seconds is not None and seconds <= high_seconds
    reasons = (
        "REFERENCE_MATCH" if reference else "REFERENCE_MISSING",
        "ACCOUNT_MATCH" if account else "ACCOUNT_MISSING",
        "TIME_CLOSE" if close else "TIME_MISSING" if seconds is None else "TIME_NEAR",
        "MERCHANT_CONFLICT" if merchant_conflict else
        "MERCHANT_MATCH" if left_merchant and right_merchant else "MERCHANT_MISSING",
    )
    high = reference and len(left_ref) >= 6 and account and re.fullmatch(r"[0-9]{4}", left_account) and close
    return Match("HIGH_CONFIDENCE" if high and not merchant_conflict else "POTENTIAL", reasons)
