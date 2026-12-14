"""Backend-authoritative dashboard response."""

from pydantic import BaseModel

from app.modules.transactions.schemas import TransactionView


class SpendingCategory(BaseModel):
    """Personal expense total for one historical category label."""

    name: str
    amount: str


class MonthTotals(BaseModel):
    """Confirmed monetary flows for a UTC calendar month."""

    month: str
    income: str
    expenses: str


class DashboardView(MonthTotals):
    """Single-currency account and ledger summary."""

    currency: str
    total_balance: str
    savings: str
    receivables: str
    categories: list[SpendingCategory]
    trend: list[MonthTotals]
    recent_transactions: list[TransactionView]
    pending_count: int
