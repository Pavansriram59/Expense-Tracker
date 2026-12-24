"""Authentication domain service for account registration and login."""

from sqlalchemy import update
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import ForbiddenException, UnauthorizedException
from app.core.security import hash_password, password_needs_rehash, verify_password
from app.modules.auth.schemas import TokenResponse
from app.modules.auth.sessions import start_session
from app.modules.users.models import User
from app.modules.users.schemas import UserRegisterRequest
from app.modules.users.service import UserService


class AuthService:
    """Authenticate credentials before opening an independent session."""

    def __init__(self, user_service: UserService | None = None) -> None:
        self.user_service = user_service or UserService()

    async def register(self, db: AsyncSession, schema: UserRegisterRequest) -> User:
        """Register a new user account."""
        return await self.user_service.create_user(db, schema)

    async def authenticate(self, db: AsyncSession, email: str, password: str) -> TokenResponse:
        """Validate credentials and issue a session-scoped token pair."""
        user = await self.user_service.get_by_email(db, email)
        stored_hash = user.hashed_password if user else None
        if not await verify_password(password, stored_hash) or user is None:
            raise UnauthorizedException("Invalid email or password.", code="INVALID_CREDENTIALS")
        if not user.is_active:
            raise ForbiddenException("Your account has been deactivated.", code="USER_DEACTIVATED")
        if password_needs_rehash(password, user.hashed_password):
            await db.execute(
                update(User)
                .where(User.id == user.id, User.hashed_password == stored_hash)
                .values(hashed_password=await hash_password(password))
            )
        return await start_session(db, user.id)
