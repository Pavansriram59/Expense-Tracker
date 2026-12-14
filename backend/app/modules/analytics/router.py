"""Authenticated dashboard aggregation routes."""

from datetime import UTC, datetime
from typing import Annotated

from fastapi import APIRouter, Depends, Query
from sqlalchemy.ext.asyncio import AsyncSession

from app.api.deps import get_current_user
from app.core.exceptions import ValidationException
from app.db.session import get_db
from app.modules.analytics.service import AnalyticsService
from app.modules.analytics.schemas import DashboardView
from app.modules.users.models import User

router = APIRouter()
service = AnalyticsService()


@router.get("/status")
async def get_analytics_status() -> dict[str, str | bool]:
    """Confirm module availability."""
    return {"module": "analytics", "status": "active", "ready": True}


@router.get("/dashboard")
async def get_dashboard(
    owner: Annotated[User, Depends(get_current_user)],
    db: Annotated[AsyncSession, Depends(get_db)],
    month: Annotated[str | None, Query(pattern=r"^[0-9]{4}-(0[1-9]|1[0-2])$")] = None,
) -> DashboardView:
    """Aggregate the selected month and preceding five calendar months."""
    selected = month or datetime.now(UTC).strftime("%Y-%m")
    if not 1900 <= int(selected[:4]) <= 9998:
        raise ValidationException("Month must be between 1900 and 9998.")
    return await service.dashboard(db, owner.id, owner.base_currency, selected)
