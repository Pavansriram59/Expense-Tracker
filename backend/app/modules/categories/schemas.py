"""Category catalog requests and responses."""

from typing import Annotated, Literal

from pydantic import BaseModel, ConfigDict, StringConstraints, field_validator


class CategoryRename(BaseModel):
    """Replace the display name without modifying ledger history."""

    model_config = ConfigDict(extra="forbid")
    name: Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=80)]

    @field_validator("name")
    @classmethod
    def reject_null_character(cls, name: str) -> str:
        """Reject characters unsupported by PostgreSQL text."""
        if "\x00" in name:
            raise ValueError("Category name cannot contain a null character.")
        return name


class CategoryCreate(CategoryRename):
    """Add a new category for one direction."""

    direction: Literal["INCOME", "EXPENSE"]


class CategoryView(CategoryCreate):
    """One selectable default or custom category."""

    id: str
    built_in: bool
