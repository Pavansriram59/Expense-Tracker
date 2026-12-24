"""Financial account operations with ownership and archival rules."""

from datetime import datetime, timezone
from decimal import Decimal
from uuid import UUID

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import ConflictException, NotFoundException
from app.modules.accounts.models import Account
from app.modules.accounts.schemas import AccountCreate, AccountUpdate


class AccountService:
    """Manage owner-scoped account metadata and opening positions."""

    async def create(self, db: AsyncSession, owner: UUID, payload: AccountCreate) -> Account:
        """Initialize the account position without creating a financial event."""
        amount = Decimal(payload.opening_balance)
        account = Account(
            user_id=owner, name=payload.name, account_type=payload.account_type.value,
            currency=payload.currency.upper(), opening_balance=amount, current_balance=amount,
            account_number_suffix=payload.account_number_suffix,
        )
        db.add(account)
        await db.flush()
        await db.refresh(account)
        return account

    async def list_owned(self, db: AsyncSession, owner: UUID) -> list[Account]:
        """Return all accounts belonging to the owner, including archived rows."""
        query = select(Account).where(Account.user_id == owner).order_by(Account.created_at, Account.id)
        return list((await db.scalars(query)).all())

    async def get(
        self, db: AsyncSession, owner: UUID, account_id: UUID, *, lock: bool = False
    ) -> Account:
        """Retrieve an owned account without disclosing other users' accounts."""
        query = select(Account).where(Account.id == account_id, Account.user_id == owner)
        if lock:
            query = query.with_for_update()
        account = await db.scalar(query)
        if account is None:
            raise NotFoundException("Account not found.", code="ACCOUNT_NOT_FOUND")
        return account

    async def update(
        self, db: AsyncSession, owner: UUID, account_id: UUID, payload: AccountUpdate
    ) -> Account:
        """Update only allowed metadata on an active account."""
        account = await self.get(db, owner, account_id, lock=True)
        if account.archived_at is not None:
            raise ConflictException("Account is archived.", code="ACCOUNT_ARCHIVED")
        if payload.name is not None:
            account.name = payload.name
        if "account_number_suffix" in payload.model_fields_set:
            account.account_number_suffix = payload.account_number_suffix
        await db.flush()
        await db.refresh(account)
        return account

    async def archive(self, db: AsyncSession, owner: UUID, account_id: UUID) -> Account:
        """Archive an account once without deleting it or changing its position."""
        account = await self.get(db, owner, account_id, lock=True)
        if account.archived_at is None:
            account.archived_at = datetime.now(timezone.utc)
            await db.flush()
            await db.refresh(account)
        return account
