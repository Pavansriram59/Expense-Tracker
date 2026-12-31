"""Backend-authoritative dashboard response."""

from datetime import date

from pydantic import BaseModel

from app.modules.budgets.schemas import BudgetView
from app.modules.savings_goals.schemas import GoalView
from app.modules.transactions.schemas import TransactionView


class SpendingCategory(BaseModel):
    """Personal expense total for one historical category label."""

    name: str
    amount: str


class MonthTotals(BaseModel):
    """Confirmed monetary flows for an IST calendar month."""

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


class FinancialReport(BaseModel):
    """Base-currency financial activity for an inclusive IST date range."""

    currency: str
    date_from: date
    date_to: date
    income: str
    expenses: str
    savings: str
    categories: list[SpendingCategory]
    trend: list[MonthTotals]
    budgets: list[BudgetView]
    goals: list[GoalView]
