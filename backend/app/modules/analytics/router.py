"""Authenticated dashboard and analytics routes."""

from datetime import date

from fastapi import APIRouter

from app.modules.accounts.router import Database, Owner
from app.modules.analytics.schemas import DashboardView, FinancialReport
from app.modules.analytics.service import AnalyticsService
from app.modules.finance_periods import Month, current_month, report_dates

router = APIRouter()
service = AnalyticsService()


@router.get("/status")
async def get_analytics_status() -> dict[str, str | bool]:
    """Confirm module availability."""
    return {"module": "analytics", "status": "active", "ready": True}


@router.get("/dashboard")
async def get_dashboard(owner: Owner, db: Database, month: Month | None = None) -> DashboardView:
    """Aggregate the selected month and preceding five calendar months."""
    return await service.dashboard(db, owner.id, owner.base_currency, month or current_month())


@router.get("/report")
async def get_financial_report(
    owner: Owner, db: Database, date_from: date | None = None, date_to: date | None = None,
) -> FinancialReport:
    """Summarize an IST date range with budgets and savings progress."""
    start, end = report_dates(date_from, date_to)
    return await service.report(db, owner.id, owner.base_currency, start, end)
