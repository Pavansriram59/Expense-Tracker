"""Default and custom category catalog operations."""

from uuid import UUID

from sqlalchemy import select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import ConflictException, NotFoundException
from app.modules.categories.models import Category
from app.modules.categories.schemas import CategoryCreate, CategoryView

DEFAULTS = (
    CategoryView(id="salary", name="Salary", direction="INCOME", built_in=True),
    CategoryView(id="freelance", name="Freelance", direction="INCOME", built_in=True),
    CategoryView(id="housing", name="Housing", direction="EXPENSE", built_in=True),
    CategoryView(id="food", name="Food & dining", direction="EXPENSE", built_in=True),
    CategoryView(id="transport", name="Transport", direction="EXPENSE", built_in=True),
    CategoryView(id="shopping", name="Shopping", direction="EXPENSE", built_in=True),
    CategoryView(id="other", name="Other", direction="EXPENSE", built_in=True),
)


def _view(row: Category) -> CategoryView:
    return CategoryView(id=str(row.id), name=row.name, direction=row.direction, built_in=False)


async def _save(db: AsyncSession, row: Category, name: str) -> CategoryView:
    key = name.casefold()
    if any(item.direction == row.direction and item.name.casefold() == key for item in DEFAULTS):
        raise ConflictException("A category with this name already exists.", code="CATEGORY_EXISTS")
    try:
        async with db.begin_nested():
            row.name = name
            row.name_key = key
            db.add(row)
            await db.flush()
    except IntegrityError as error:
        raise ConflictException("A category with this name already exists.", code="CATEGORY_EXISTS") from error
    return _view(row)


class CategoryService:
    """Manage default and user-owned category choices."""

    async def list_categories(self, db: AsyncSession, owner: UUID) -> list[CategoryView]:
        """Return defaults plus the caller's custom choices."""
        rows = await db.scalars(select(Category).where(Category.user_id == owner).order_by(Category.name, Category.id))
        return [*DEFAULTS, *(_view(row) for row in rows)]


    async def create(self, db: AsyncSession, owner: UUID, payload: CategoryCreate) -> CategoryView:
        """Create a custom category, with uniqueness enforced across concurrent requests."""
        return await _save(db, Category(user_id=owner, direction=payload.direction), payload.name)


    async def rename(self, db: AsyncSession, owner: UUID, category_id: str, name: str) -> CategoryView:
        """Rename one owned choice or reject attempts to mutate defaults."""
        if any(item.id == category_id for item in DEFAULTS):
            raise ConflictException("Default categories cannot be edited.", code="CATEGORY_BUILT_IN")
        try:
            key = UUID(category_id)
        except ValueError as error:
            raise NotFoundException("Category not found.", code="CATEGORY_NOT_FOUND") from error
        row = await db.scalar(select(Category).where(Category.id == key, Category.user_id == owner).with_for_update())
        if row is None:
            raise NotFoundException("Category not found.", code="CATEGORY_NOT_FOUND")
        return await _save(db, row, name)
