"""Server-side 3-tier UPI/merchant categorization: learned rules -> keyword rules -> None."""

import re
from uuid import UUID

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.modules.transactions.models import MerchantCategoryRule


def _word_regex(*terms: str) -> re.Pattern[str]:
    pattern = "|".join(rf"(?<![a-z0-9]){re.escape(term)}(?![a-z0-9])" for term in terms)
    return re.compile(pattern)


_EXPENSE_RULES: tuple[tuple[str, re.Pattern[str]], ...] = (
    ("Food & dining", _word_regex(
        "swiggy", "zomato", "starbucks", "mcdonald", "kfc", "domino", "pizza",
        "burger", "cafe", "coffee", "bakery", "restaurant", "dining", "biryani",
        "subway", "dunkin", "tea", "chai", "barbeque", "haldiram",
    )),
    ("Groceries", _word_regex(
        "blinkit", "zepto", "bigbasket", "instamart", "dmart", "d-mart", "jiomart",
        "grofers", "supermarket", "grocery", "groceries", "fresh", "organic",
        "more retail", "reliance smart", "spencer",
    )),
    ("Shopping", _word_regex(
        "amazon", "flipkart", "myntra", "ajio", "meesho", "nykaa", "croma",
        "reliance digital", "decathlon", "ikea", "zara", "h&m", "uniqlo",
        "westside", "lifestyle", "mall", "store",
    )),
    ("Transport", _word_regex(
        "uber", "ola", "rapido", "namma yatri", "metro", "irctc", "petrol",
        "diesel", "fuel", "hpcl", "bpcl", "iocl", "indian oil", "shell",
        "fastag", "parking", "toll", "bmtc", "redbus",
    )),
    ("Travel", _word_regex(
        "indigo", "air india", "vistara", "spicejet", "akasa", "makemytrip",
        "goibibo", "cleartrip", "airbnb", "booking.com", "oyo", "hotel",
        "resort", "flight", "airport", "agoda",
    )),
    ("Bills & utilities", _word_regex(
        "bescom", "electricity", "power", "water bill", "gas bill", "indane",
        "hp gas", "bharat gas", "broadband", "act fibernet", "airtel", "jio",
        "vodafone", "vi prepaid", "bsnl", "recharge", "utility", "utilities",
        "tata power", "adani electricity",
    )),
    ("Subscriptions", _word_regex(
        "netflix", "spotify", "amazon prime", "prime video", "hotstar", "disney",
        "youtube premium", "apple.com", "icloud", "google one", "chatgpt",
        "openai", "github", "microsoft 365", "adobe", "subscription",
    )),
    ("Health", _word_regex(
        "apollo", "pharmeasy", "1mg", "tata 1mg", "medplus", "netmeds",
        "hospital", "clinic", "pharmacy", "doctor", "diagnostic", "lab",
        "dental", "health", "cult.fit", "gym",
    )),
    ("Entertainment", _word_regex(
        "bookmyshow", "pvr", "inox", "cinepolis", "cinema", "movie",
        "ticket", "concert", "event", "steam", "playstation", "xbox",
    )),
    ("Education", _word_regex(
        "udemy", "coursera", "edx", "tuition", "university", "college",
        "school", "exam fee", "books", "library",
    )),
    ("Housing", _word_regex(
        "rent", "nobroker", "landlord", "maintenance", "society", "housing",
        "lease", "brokerage",
    )),
)

_INCOME_RULES: tuple[tuple[str, re.Pattern[str]], ...] = (
    ("Salary", _word_regex(
        "salary", "payroll", "stipend", "paycheck", "sal cr", "monthly pay",
    )),
    ("Refund", _word_regex(
        "refund", "refunds", "reversal", "reversed", "chargeback", "returned", "return",
    )),
    ("Cashback & rewards", _word_regex(
        "cashback", "cash back", "reward", "rewards", "bonus", "referral", "perk",
    )),
    ("Interest & dividends", _word_regex(
        "interest", "int.pd", "int pd", "dividend", "dividends", "fd int", "savings int",
    )),
    ("Freelance", _word_regex(
        "freelance", "invoice", "consulting", "retainer", "client payment", "payout",
    )),
    ("Reimbursement", _word_regex(
        "reimbursement", "reimbursed", "splitwise", "split settle", "settle",
    )),
)


def normalize_payee(value: str | None) -> str:
    """Normalize a merchant or UPI VPA deterministically while preserving @handle."""
    if not value:
        return ""
    lowered = value.strip().casefold()
    # Keep alphanumeric, spaces, and UPI VPA punctuation (@, ., _, -).
    cleaned = re.sub(r"[^\w\s@.\-]+", " ", lowered)
    return re.sub(r"\s+", " ", cleaned).strip()[:200]


def suggest_category(direction: str, payee: str | None) -> str | None:
    """Suggest a built-in category label using deterministic merchant keywords."""
    if direction not in {"INCOME", "EXPENSE"}:
        return None
    haystack = normalize_payee(payee)
    if not haystack:
        return None
    rules = _INCOME_RULES if direction == "INCOME" else _EXPENSE_RULES
    for label, pattern in rules:
        if pattern.search(haystack):
            return label
    return None


async def resolve_category(
    db: AsyncSession, owner: UUID, direction: str, payee: str | None,
) -> tuple[str | None, str | None]:
    """Return (category, source) using learned rule -> keyword rule -> (None, None)."""
    if direction not in {"INCOME", "EXPENSE"}:
        return None, None
    key = normalize_payee(payee)
    if key:
        learned = await db.scalar(select(MerchantCategoryRule.category).where(
            MerchantCategoryRule.user_id == owner,
            MerchantCategoryRule.direction == direction,
            MerchantCategoryRule.normalized_payee == key,
        ))
        if learned:
            return learned, "LEARNED"
    suggested = suggest_category(direction, payee)
    if suggested:
        return suggested, "RULE"
    return None, None


async def learn_category_rule(
    db: AsyncSession, owner: UUID, direction: str, payee: str | None, category: str | None,
) -> None:
    """Upsert an owner-scoped learned payee/VPA rule without logging PII."""
    if direction not in {"INCOME", "EXPENSE"} or not category:
        return
    key = normalize_payee(payee)
    label = category.strip()
    if not key or not label or label.casefold() == "uncategorized":
        return
    existing = await db.scalar(select(MerchantCategoryRule).where(
        MerchantCategoryRule.user_id == owner,
        MerchantCategoryRule.direction == direction,
        MerchantCategoryRule.normalized_payee == key,
    ))
    if existing is None:
        db.add(MerchantCategoryRule(
            user_id=owner, direction=direction, normalized_payee=key, category=label,
        ))
    else:
        existing.category = label
    await db.flush()
