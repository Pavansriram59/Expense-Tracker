"""Ingest minimized inputs without contacting a source provider."""

from dataclasses import dataclass
from decimal import Decimal
from uuid import UUID

from .contracts import ObservationFacts, PendingStore, SourceAdapter, SourceMetadata, normalize


@dataclass(frozen=True)
class StructuredAdapter:
    """Accept already-parsed facts and confidence from a trusted source boundary."""

    source: str

    def parse(self, value: tuple[ObservationFacts, Decimal]) -> tuple[ObservationFacts, Decimal]:
        """Pass minimized structured data to the common normalizer."""
        return value


manual = StructuredAdapter("manual")
android_sms = StructuredAdapter("android_sms")
gmail = StructuredAdapter("gmail")


async def ingest[Input](
    owner: UUID,
    adapter: SourceAdapter[Input],
    payload: Input,
    metadata: SourceMetadata,
    pending: PendingStore,
) -> UUID:
    """Normalize and stage a delivery without changing balances."""
    return await pending.stage(owner, metadata, normalize(adapter, payload))
