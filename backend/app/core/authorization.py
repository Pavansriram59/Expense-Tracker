"""Shared checks for user-owned resources."""

from uuid import UUID

from app.core.exceptions import NotFoundException


def require_owner(user_id: UUID, owner_id: UUID) -> None:
    """Conceal a user-owned resource from callers without ownership."""
    if user_id != owner_id:
        raise NotFoundException()
