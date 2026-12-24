"""Database package initialization."""

from importlib import import_module

from app.db.base import Base, GUID, SoftDeleteMixin, TimestampMixin, UUIDPrimaryKeyMixin

_SESSION_EXPORTS = {"engine", "AsyncSessionLocal", "get_db", "close_db_engine"}

__all__ = [
    "Base",
    "GUID",
    "TimestampMixin",
    "SoftDeleteMixin",
    "UUIDPrimaryKeyMixin",
    "engine",
    "AsyncSessionLocal",
    "get_db",
    "close_db_engine",
]


def __getattr__(name: str) -> object:
    """Do not build the runtime engine when Alembic imports model metadata."""
    if name in _SESSION_EXPORTS:
        return getattr(import_module("app.db.session"), name)
    raise AttributeError(name)
