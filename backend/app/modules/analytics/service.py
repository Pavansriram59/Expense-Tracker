"""Aggregate confirmed payments and authoritative account balances."""

from datetime import date, timedelta
from uuid import UUID

from sqlalchemy import func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.modules.accounts.models import Account
from app.modules.analytics.schemas import DashboardView, FinancialReport, MonthTotals, SpendingCategory
from app.modules.budgets.service import BudgetService
from app.modules.finance_periods import boundary
from app.modules.ingestion.repository import PendingCandidate
from app.modules.savings_goals.service import GoalService
from app.modules.split_expenses.queries import receivables
from app.modules.split_expenses.schemas import money
from app.modules.transactions.financial_totals import ZERO, FinancialMonth, financial_months, spending_categories
from app.modules.transactions.models import Transaction
from app.modules.transactions.postings import lock_owner
from app.modules.transactions.queries import sources_for
from app.modules.transactions.schemas import TransactionView


def _trend(months: list[FinancialMonth]) -> list[MonthTotals]:
    return [MonthTotals(month=row.month, income=money(row.income), expenses=money(row.expenses)) for row in months]


def _categories(months: list[FinancialMonth]) -> list[SpendingCategory]:
    return [SpendingCategory(name=name, amount=money(amount)) for name, amount in spending_categories(months)]


async def _recent(db: AsyncSession, owner: UUID, currency: str) -> list[TransactionView]:
    row = Transaction
    recent = list(await db.scalars(
        select(row).where(row.user_id == owner, row.currency == currency, row.voided_at.is_(None))
        .order_by(row.transaction_date.desc(), row.id.desc()).limit(5)
    ))
    sources = await sources_for(db, owner, [entry.id for entry in recent])
    return [
        TransactionView.model_validate(entry).model_copy(update={"sources": sources.get(entry.id, [])})
        for entry in recent
    ]


class AnalyticsService:
    """Serve owner-scoped financial aggregations."""

    async def dashboard(self, db: AsyncSession, owner: UUID, currency: str, month: str) -> DashboardView:
        """Return the original dashboard shape using shared canonical totals."""
        await lock_owner(db, owner, read=True)
        outstanding = await receivables(db, owner)
        owed = sum((amounts.get(currency, ZERO) for amounts in outstanding.values()), ZERO)
        balance = await db.scalar(select(func.sum(Account.current_balance)).where(
            Account.user_id == owner, Account.currency == currency,
        ))
        pending = await db.scalar(select(func.count()).select_from(PendingCandidate).where(
            PendingCandidate.owner_id == owner, PendingCandidate.status == "PENDING",
        ))
        totals = await financial_months(db, owner, currency, boundary(month, -5), boundary(month, 1))
        selected = totals[month]
        trend = _trend(list(totals.values()))
        return DashboardView(
            **trend[-1].model_dump(), currency=currency, total_balance=money(balance or ZERO),
            savings=money(selected.income - selected.expenses), receivables=money(owed),
            categories=_categories([selected]), trend=trend, recent_transactions=await _recent(db, owner, currency),
            pending_count=pending or 0,
        )

    async def report(
        self, db: AsyncSession, owner: UUID, currency: str, start: date, end: date,
    ) -> FinancialReport:
        """Compare UTC monthly flows and budgets without counting virtual savings as expense."""
        await lock_owner(db, owner, read=True)
        totals = await financial_months(db, owner, currency, start, end + timedelta(days=1))
        months = list(totals.values())
        income = sum((row.income for row in months), ZERO)
        expense = sum((row.expenses for row in months), ZERO)
        return FinancialReport(
            currency=currency, date_from=start, date_to=end, income=money(income), expenses=money(expense),
            savings=money(income - expense), categories=_categories(months), trend=_trend(months),
            budgets=await BudgetService().report(db, owner, currency, totals),
            goals=await GoalService().list_owned(db, owner, currency),
        )
