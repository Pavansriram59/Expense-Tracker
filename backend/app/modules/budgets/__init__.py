"""Budgets module package."""

from app.modules._exports import lazy_exports

__all__ = ["router", "BudgetService"]
__getattr__ = lazy_exports(__name__, "BudgetService")
