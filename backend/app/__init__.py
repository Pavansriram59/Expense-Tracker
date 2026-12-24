"""Personal Finance Tracker Backend Application Package."""

from importlib import import_module

__all__ = ["app", "create_app"]


def __getattr__(name: str) -> object:
    """Expose application entry points without starting API configuration on model imports."""
    if name in __all__:
        return getattr(import_module("app.main"), name)
    raise AttributeError(name)
