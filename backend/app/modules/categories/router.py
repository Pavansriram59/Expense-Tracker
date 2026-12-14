"""Authenticated category catalog routes."""

from typing import Annotated

from fastapi import APIRouter, Depends
from sqlalchemy.ext.asyncio import AsyncSession

from app.api.deps import get_current_user
from app.db.session import get_db
from app.modules.categories.service import CategoryService
from app.modules.categories.schemas import CategoryCreate, CategoryRename, CategoryView
from app.modules.users.models import User

router = APIRouter()
service = CategoryService()
Owner = Annotated[User, Depends(get_current_user)]
Database = Annotated[AsyncSession, Depends(get_db)]


@router.get("/status")
async def get_categories_status() -> dict[str, str | bool]:
    """Confirm module availability."""
    return {"module": "categories", "status": "active", "ready": True}


@router.get("")
async def list_categories(owner: Owner, db: Database) -> list[CategoryView]:
    """Return default and owned custom categories."""
    return await service.list_categories(db, owner.id)


@router.post("", status_code=201)
async def create(payload: CategoryCreate, owner: Owner, db: Database) -> CategoryView:
    """Create an owned custom category."""
    return await service.create(db, owner.id, payload)


@router.patch("/{category_id}")
async def rename(category_id: str, payload: CategoryRename, owner: Owner, db: Database) -> CategoryView:
    """Rename an owned custom category."""
    return await service.rename(db, owner.id, category_id, payload.name)
