"""Financial account operations with ownership and archival rules."""

from datetime import datetime, timezone
from decimal import Decimal
from uuid import UUID

from sqlalchemy import or_, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import ConflictException, NotFoundException, ValidationException
from app.modules.accounts.models import Account
from app.modules.accounts.schemas import AccountCreate, AccountType, AccountUpdate
from app.modules.transactions.models import Transaction
from app.modules.transactions.postings import BALANCE_LIMIT, lock_owner


async def _net_confirmed_effects(db: AsyncSession, owner: UUID, account_id: UUID) -> Decimal:
    """Sum signed effects of all non-voided transactions touching this account."""
    rows = await db.execute(
        select(
            Transaction.transaction_type,
            Transaction.account_id,
            Transaction.to_account_id,
            Transaction.amount,
        ).where(
            Transaction.user_id == owner,
            Transaction.voided_at.is_(None),
            or_(Transaction.account_id == account_id, Transaction.to_account_id == account_id),
        )
    )
    total = Decimal("0.00")
    for tx_type, source_id, dest_id, amount in rows.all():
        value = Decimal(amount)
        if tx_type == "TRANSFER":
            if source_id == account_id:
                total -= value
            if dest_id == account_id:
                total += value
        elif source_id == account_id:
            total += value if tx_type == "INCOME" else -value
    return total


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
        """Update allowed metadata and optionally recompute balance from a new opening balance."""
        if payload.opening_balance is not None:
            await lock_owner(db, owner)
        account = await self.get(db, owner, account_id, lock=True)
        if account.archived_at is not None:
            raise ConflictException("Account is archived.", code="ACCOUNT_ARCHIVED")
        if payload.name is not None:
            account.name = payload.name
        if "account_number_suffix" in payload.model_fields_set:
            account.account_number_suffix = payload.account_number_suffix
        if payload.opening_balance is not None:
            new_opening = Decimal(payload.opening_balance)
            if account.account_type == AccountType.CREDIT_CARD.value and new_opening > 0:
                raise ValidationException("An opening card liability must be zero or negative.")
            if account.account_type != AccountType.CREDIT_CARD.value and new_opening < 0:
                raise ValidationException("An opening asset balance must be zero or positive.")
            new_balance = new_opening + await _net_confirmed_effects(db, owner, account.id)
            if abs(new_balance) > BALANCE_LIMIT:
                raise ConflictException(
                    "Account balance would exceed storage limits.", code="BALANCE_LIMIT"
                )
            account.opening_balance = new_opening
            account.current_balance = new_balance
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


async def ensure_suffix_account(
    db: AsyncSession,
    owner: UUID,
    currency: str,
    suffix: str | None,
    *,
    account_label: str | None = None,
    is_credit_card: bool = False,
) -> None:
    """Create a unique zero-balance account once for a valid 4-digit suffix and currency."""
    if not suffix or len(suffix) != 4 or not suffix.isascii() or not suffix.isdigit():
        return
    existing = await db.scalar(select(Account.id).where(
        Account.user_id == owner,
        Account.currency == currency,
        Account.account_number_suffix == suffix,
    ).limit(1))
    if existing is not None:
        return
    name = account_label or (f"Credit Card ••{suffix}" if is_credit_card else f"Account ••{suffix}")
    account_type = AccountType.CREDIT_CARD if is_credit_card else AccountType.BANK
    await AccountService().create(
        db, owner,
        AccountCreate(
            name=name, account_type=account_type, currency=currency,
            opening_balance="0.00", account_number_suffix=suffix,
        ),
    )
