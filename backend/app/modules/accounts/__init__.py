"""Accounts module package."""

from app.modules._exports import lazy_exports

__all__ = ["router", "AccountService"]
__getattr__ = lazy_exports(__name__, "AccountService")
