"""Authenticated financial account routes."""

from typing import Annotated
from uuid import UUID

from fastapi import APIRouter, Depends
from sqlalchemy.ext.asyncio import AsyncSession

from app.api.deps import get_current_user
from app.db.session import get_db
from app.modules.accounts.models import Account
from app.modules.accounts.schemas import AccountCreate, AccountResponse, AccountUpdate
from app.modules.accounts.service import AccountService
from app.modules.users.models import User

router = APIRouter()
service = AccountService()
Owner = Annotated[User, Depends(get_current_user)]
Database = Annotated[AsyncSession, Depends(get_db)]


@router.get("/status")
async def get_accounts_status() -> dict[str, str | bool]:
    """Confirm module availability."""
    return {"module": "accounts", "status": "active", "ready": True}


@router.get("", response_model=list[AccountResponse])
async def list_accounts(owner: Owner, db: Database) -> list[Account]:
    """List the signed-in user's accounts."""
    return await service.list_owned(db, owner.id)


@router.post("", status_code=201, response_model=AccountResponse)
async def create_account(payload: AccountCreate, owner: Owner, db: Database) -> Account:
    """Create an account for the signed-in user."""
    return await service.create(db, owner.id, payload)


@router.get("/{account_id}", response_model=AccountResponse)
async def get_account(account_id: UUID, owner: Owner, db: Database) -> Account:
    """Read one owned financial account."""
    return await service.get(db, owner.id, account_id)


@router.patch("/{account_id}", response_model=AccountResponse)
async def update_account(
    account_id: UUID, payload: AccountUpdate, owner: Owner, db: Database
) -> Account:
    """Edit metadata of one active owned account."""
    return await service.update(db, owner.id, account_id, payload)


@router.post("/{account_id}/archive", response_model=AccountResponse)
async def archive_account(account_id: UUID, owner: Owner, db: Database) -> Account:
    """Archive one owned financial account."""
    return await service.archive(db, owner.id, account_id)
