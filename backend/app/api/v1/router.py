"""Master API v1 router consolidating all modular monolith domain endpoints."""

from fastapi import APIRouter

from app.modules.email_connections.router import router as email_connections_router
from app.modules.ingestion.router import router as ingestion_router
from app.modules.accounts import router as accounts_router
from app.modules.analytics import router as analytics_router
from app.modules.auth import router as auth_router
from app.modules.auth.browser import router as browser_auth_router
from app.modules.budgets import router as budgets_router
from app.modules.categories import router as categories_router
from app.modules.transactions import router as transactions_router
from app.modules.savings_goals.router import router as savings_goals_router
from app.modules.recurring.router import router as recurring_router
from app.modules.settlements.router import router as settlements_router
from app.modules.split_expenses.router import friends_router, groups_router
from app.modules.split_expenses.router import router as split_expenses_router
from app.modules.transactions.router import review_router, transfer_router
from app.modules.users import router as users_router

api_v1_router = APIRouter()

api_v1_router.include_router(auth_router, prefix="/auth", tags=["auth"])
api_v1_router.include_router(browser_auth_router, prefix="/auth", tags=["auth"])
api_v1_router.include_router(users_router, prefix="/users", tags=["users"])
api_v1_router.include_router(accounts_router, prefix="/accounts", tags=["accounts"])
api_v1_router.include_router(transactions_router, prefix="/transactions", tags=["transactions"])
api_v1_router.include_router(categories_router, prefix="/categories", tags=["categories"])
api_v1_router.include_router(friends_router, prefix="/friends", tags=["friends"])
api_v1_router.include_router(groups_router, prefix="/split-groups", tags=["split-groups"])
api_v1_router.include_router(split_expenses_router, prefix="/splits", tags=["split-expenses"])
api_v1_router.include_router(settlements_router, prefix="/settlements", tags=["settlements"])
api_v1_router.include_router(budgets_router, prefix="/budgets", tags=["budgets"])
api_v1_router.include_router(savings_goals_router, prefix="/savings-goals", tags=["savings-goals"])
api_v1_router.include_router(recurring_router)
api_v1_router.include_router(analytics_router, prefix="/analytics", tags=["analytics"])
api_v1_router.include_router(ingestion_router)
api_v1_router.include_router(review_router)
api_v1_router.include_router(transfer_router, prefix="/accounts", tags=["accounts"])
api_v1_router.include_router(email_connections_router)
