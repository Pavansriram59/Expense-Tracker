"""Users module package."""

from app.modules._exports import lazy_exports

__all__ = ["router", "UserService"]
__getattr__ = lazy_exports(__name__, "UserService")
