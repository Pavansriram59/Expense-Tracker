"""Google Gmail API adapter. Raw message data lives only in request memory."""

import base64
import binascii
from datetime import UTC, date, datetime
from email.utils import parsedate_to_datetime
from html.parser import HTMLParser
from typing import Annotated

import httpx
from pydantic import BaseModel, Field, StringConstraints, ValidationError

from app.modules.finance_periods import ist_midnight

from .gmail_parser import MAX_ALERT

_API = "https://gmail.googleapis.com/gmail/v1/users/me/messages"
_MAILBOX = "https://gmail.googleapis.com/gmail/v1/users/me"
MessageId = Annotated[str, StringConstraints(pattern=r"^[A-Za-z0-9_-]{1,128}$")]
HistoryId = Annotated[str, StringConstraints(pattern=r"^[0-9]{1,32}$")]
_LOOKUP = "{debited credited charged spent paid deposited received withdrawn refund refunded reversal reversed}"
PAGE_SIZE = 5
_MAX_RESPONSE = 512 * 1024


class GmailUnauthorized(Exception):
    """The mailbox rejected the credential or its scope."""


class GmailFailure(Exception):
    """Sanitized mailbox failure; optionally retry after the supplied interval."""

    def __init__(self, *, retryable: bool = False, retry_after: int = 0, status: int | None = None) -> None:
        super().__init__("Gmail message retrieval failed.")
        self.retryable = retryable
        self.retry_after = retry_after
        self.status = status


class MessageRef(BaseModel):
    """Opaque server-provided message identifier."""

    id: MessageId


class GmailPage(BaseModel):
    """One bounded page, with its cursor for the same historical query."""

    messages: list[MessageRef] = Field(default_factory=list, max_length=PAGE_SIZE)
    nextPageToken: str | None = Field(default=None, min_length=1, max_length=2048)


class GmailWatermark(BaseModel):
    """Mailbox history ID without address or other profile data."""

    historyId: HistoryId


class HistoryAddition(BaseModel):
    """Typed change record entry; only the referenced message is needed."""

    message: MessageRef


class HistoryRecord(BaseModel):
    """Ignore redundant generic history messages and other change types."""

    messagesAdded: list[HistoryAddition] = Field(default_factory=list)


class GmailHistoryPage(GmailWatermark):
    """One bounded history page and the mailbox's current history ID."""

    history: list[HistoryRecord] = Field(default_factory=list, max_length=PAGE_SIZE)
    nextPageToken: str | None = Field(default=None, min_length=1, max_length=2048)


class MessagePart(BaseModel):
    """Supported inline Gmail MIME metadata and data; never used for persistence."""

    mimeType: str = ""
    body: dict[str, object] = Field(default_factory=dict, repr=False)
    parts: list["MessagePart"] = Field(default_factory=list, repr=False)
    filename: str = Field(default="", repr=False)


class GmailMessage(BaseModel):
    """A single fetched message with Gmail's delivery time for range filtering."""

    id: MessageId
    internalDate: int = Field(ge=0, le=253402300799999)
    payload: MessagePart = Field(repr=False)


def day_epoch(day: date) -> int:
    """Convert an IST calendar date (00:00 IST) to Gmail's Unix-second query convention."""
    return int(ist_midnight(day).timestamp())


def _retry_after(value: str | None) -> int:
    if not value:
        return 0
    try:
        return min(86_400, max(0, int(value)))
    except ValueError:
        try:
            when = parsedate_to_datetime(value)
            return min(86_400, max(0, int((when - datetime.now(UTC)).total_seconds())))
        except (ValueError, TypeError, OverflowError):
            return 0


class GmailApi:
    """Read an authorized mailbox through the official HTTPS API."""

    def __init__(self, http: httpx.AsyncClient) -> None:
        self.http = http

    async def list_page(self, token: str, start: date, end: date, cursor: str | None) -> GmailPage:
        """List one page of likely transaction alerts in an IST delivery window."""
        # Widen the provider's second-granularity lower bound, then check exact milliseconds.
        query = f"after:{day_epoch(start) - 1} before:{day_epoch(end)} {_LOOKUP}"
        params = {"q": query, "maxResults": str(PAGE_SIZE)}
        if cursor is not None:
            params["pageToken"] = cursor
        return await self._get(_API, token, params, GmailPage)

    async def message(self, token: str, message_id: str) -> GmailMessage:
        """Fetch one message without requesting any separate attachments."""
        message = await self._get(f"{_API}/{message_id}", token, {"format": "full"}, GmailMessage)
        if message.id != message_id:
            raise GmailFailure()
        return message

    async def watermark(self, token: str) -> GmailWatermark:
        """Capture a bootstrap checkpoint before scanning a mailbox."""
        return await self._get(f"{_MAILBOX}/profile", token, {"fields": "historyId"}, GmailWatermark)

    async def history(self, token: str, start: str, cursor: str | None) -> GmailHistoryPage:
        """Read added message references only; do not fetch deleted or relabeled records."""
        params = {
            "startHistoryId": start, "maxResults": str(PAGE_SIZE), "historyTypes": "messageAdded",
            "fields": "historyId,nextPageToken,history(messagesAdded(message(id)))",
        }
        if cursor is not None:
            params["pageToken"] = cursor
        return await self._get(f"{_MAILBOX}/history", token, params, GmailHistoryPage)

    async def _get[Payload: BaseModel](
        self, url: str, token: str, params: dict[str, str], schema: type[Payload],
    ) -> Payload:
        try:
            async with self.http.stream("GET", url, params=params, headers={"Authorization": f"Bearer {token}"}) as result:
                payload = bytearray()
                # Only a 403 needs a body to distinguish scope loss from provider throttling.
                if result.status_code not in {200, 403}:
                    self._check_status(result, payload)
                async for chunk in result.aiter_bytes(chunk_size=16_384):
                    payload.extend(chunk)
                    if len(payload) > _MAX_RESPONSE:
                        raise GmailFailure()
                self._check_status(result, payload)
                return schema.model_validate_json(payload)
        except httpx.RequestError:
            raise GmailFailure(retryable=True) from None
        except (ValidationError, RecursionError):
            raise GmailFailure() from None

    @staticmethod
    def _check_status(result: httpx.Response, payload: bytearray) -> None:
        if result.status_code == 200:
            return
        if result.status_code == 401 or (
            result.status_code == 403 and any(reason in payload for reason in (
                b'insufficientPermissions', b'ACCESS_TOKEN_SCOPE_INSUFFICIENT',
            ))
        ):
            raise GmailUnauthorized()
        limited = result.status_code == 403 and any(reason in payload for reason in (
            b'rateLimitExceeded', b'userRateLimitExceeded', b'quotaExceeded',
        ))
        raise GmailFailure(
            retryable=limited or result.status_code == 429 or result.status_code >= 500,
            retry_after=_retry_after(result.headers.get("Retry-After")),
            status=result.status_code,
        )


class _VisibleText(HTMLParser):
    """Read body text, without fetching externally referenced resources."""

    def __init__(self) -> None:
        super().__init__(convert_charrefs=True)
        self.segments: list[str] = []
        self.hidden = 0

    def handle_starttag(self, tag: str, attrs: list[tuple[str, str | None]]) -> None:
        if tag in {"head", "script", "style", "blockquote", "template"}:
            self.hidden += 1

    def handle_endtag(self, tag: str) -> None:
        if tag in {"head", "script", "style", "blockquote", "template"}:
            self.hidden = max(0, self.hidden - 1)

    def handle_data(self, data: str) -> None:
        if not self.hidden:
            self.segments.append(data)


def _text_parts(part: MessagePart) -> list[tuple[str, str]]:
    if part.filename:
        return []
    if part.mimeType.startswith("multipart/"):
        return [item for child in part.parts for item in _text_parts(child)]
    if part.mimeType not in {"text/plain", "text/html"}:
        return []
    data = part.body.get("data")
    if not isinstance(data, str):
        return []
    try:
        raw = base64.b64decode(data + "=" * (-len(data) % 4), altchars=b"-_", validate=True)
        return [(part.mimeType, raw.decode("utf-8"))]
    except (binascii.Error, UnicodeError, ValueError):
        raise GmailFailure() from None


def message_text(message: GmailMessage) -> str:
    """Prefer plain inline text; accept a bounded HTML body without rendering it."""
    parts = _text_parts(message.payload)
    plain = [text for kind, text in parts if kind == "text/plain" and text.strip()]
    if plain:
        return "\n".join(plain)
    html = "\n".join(text for kind, text in parts if kind == "text/html")
    if len(html) > MAX_ALERT * 4:
        raise GmailFailure()
    parser = _VisibleText()
    try:
        parser.feed(html)
        parser.close()
    except (AssertionError, ValueError):
        # HTMLParser errors can include unsanitized fragments from the provider body.
        raise GmailFailure() from None
    return " ".join(parser.segments)
