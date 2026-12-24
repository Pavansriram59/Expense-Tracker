"""Integer-cent allocation rules independent of persistence or clients."""

from decimal import Decimal
from uuid import UUID

from app.core.exceptions import ValidationException
from app.modules.split_expenses.schemas import Allocation


def cents(amount: Decimal | str) -> int:
    """Convert an already validated fixed-point value to integer cents."""
    return int(Decimal(amount) * 100)


def decimal_amount(units: int) -> Decimal:
    """Convert integer cents back to a numeric database amount."""
    return Decimal(units).scaleb(-2)


def apportion(total: int, weights: list[int]) -> list[int]:
    """Allocate total by largest remainder, retaining input order for ties."""
    denominator = sum(weights)
    quotients = [divmod(total * weight, denominator) for weight in weights]
    result = [whole for whole, _ in quotients]
    priority = sorted(range(len(weights)), key=lambda index: -quotients[index][1])
    for index in priority[:total - sum(result)]:
        result[index] += 1
    return result


def allocate(amount: Decimal, request: Allocation) -> dict[UUID | None, int]:
    """Validate strategy and produce a complete payment allocation."""
    people = [None, *(member.friend_id for member in request.members)]
    if len(set(people)) != len(people):
        raise ValidationException("A friend can only appear once.", code="INVALID_ALLOCATION")
    values = [request.personal_value, *(member.value for member in request.members)]
    total = cents(amount)
    if request.strategy == "EQUAL":
        if any(value is not None for value in values):
            raise ValidationException("Equal splits take no share values.", code="INVALID_ALLOCATION")
        shares = apportion(total, [1] * len(values))
    else:
        if any(value is None for value in values):
            raise ValidationException("Enter every share, including your own.", code="INVALID_ALLOCATION")
        units = [cents(value) for value in values if value is not None]
        expected = total if request.strategy == "EXACT" else 10_000
        if sum(units) != expected:
            raise ValidationException("Shares do not add up to the required total.", code="INVALID_ALLOCATION")
        shares = units if request.strategy == "EXACT" else apportion(total, units)
    if not any(shares[1:]):
        raise ValidationException("At least one friend must owe a positive share.", code="INVALID_ALLOCATION")
    return dict(zip(people, shares, strict=True))
