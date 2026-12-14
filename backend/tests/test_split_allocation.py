"""Exact and deterministic split allocation tests."""

from decimal import Decimal
from uuid import UUID

import pytest

from app.core.exceptions import ValidationException
from app.modules.split_expenses.allocation import allocate, apportion
from app.modules.split_expenses.schemas import Allocation

FRIEND = UUID(int=1)
OTHER = UUID(int=2)


@pytest.mark.parametrize(
    ("strategy", "personal", "values", "expected"),
    [
        ("EQUAL", None, (None, None), [334, 334, 333]),
        ("EXACT", "1.01", ("4", "5"), [101, 400, 500]),
        ("PERCENTAGE", "33.33", ("33.34", "33.33"), [334, 334, 333]),
    ],
)
def test_allocations(strategy: str, personal: str | None, values: tuple, expected: list[int]) -> None:
    """Allocate all 1001 cents without float arithmetic or rounding drift."""
    request = Allocation(
        strategy=strategy,
        personal_value=personal,
        members=[{"friend_id": friend, "value": value}
                 for friend, value in zip((FRIEND, OTHER), values, strict=True)],
    )
    assert allocate(Decimal("10.01"), request) == dict(zip((None, FRIEND, OTHER), expected, strict=True))


@pytest.mark.parametrize("strategy", ["EXACT", "PERCENTAGE"])
def test_bad_sum(strategy: str) -> None:
    """Reject a mismatched allocation rather than silently inventing residual shares."""
    request = Allocation(strategy=strategy, personal_value="1", members=[{"friend_id": FRIEND, "value": "1"}])
    with pytest.raises(ValidationException):
        allocate(Decimal("10.01"), request)


def test_tiny_refund_and_large_totals() -> None:
    """One cent stays whole and very large totals still reconcile exactly."""
    assert apportion(1, [1, 1, 1]) == [1, 0, 0]
    assert sum(apportion(99_999_999_999_999, [3333, 3334, 3333])) == 99_999_999_999_999
