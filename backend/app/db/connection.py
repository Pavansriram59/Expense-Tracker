"""Translate PostgreSQL connection settings for the existing asyncpg dialect."""

import ssl
from typing import Any

from sqlalchemy.engine import URL, make_url
from sqlalchemy.exc import ArgumentError


def async_url(value: str) -> URL:
    """Parse a SQLAlchemy URL or a PostgreSQL provider connection string."""
    try:
        url = make_url(value)
    except (ArgumentError, ValueError):
        raise ValueError("Invalid database connection URL") from None
    if url.drivername in {"postgres", "postgresql"}:
        return url.set(drivername="postgresql+asyncpg")
    return url


def postgres_connection(
    url: URL, *, production: bool, migration: bool, timeout: int, provider: str | None = None,
) -> tuple[URL, dict[str, Any]]:
    """Apply verified TLS for managed PostgreSQL and translate libpq-style query options."""
    host = (url.host or "").lower()
    neon = host.endswith(".neon.tech")
    supabase = host.endswith(".pooler.supabase.com") or (
        host.startswith("db.") and host.endswith(".supabase.co")
    )
    if provider == "neon" and not neon:
        raise ValueError("Neon requires a Neon PostgreSQL hostname")
    if provider == "supabase" and not supabase:
        raise ValueError("Supabase requires a Supabase direct or session pooler hostname")
    if supabase and url.port not in (None, 5432):
        raise ValueError("Supabase requires direct or session mode on port 5432, not transaction mode")
    if migration and neon and "-pooler" in host.split(".", 1)[0]:
        raise ValueError("Neon migration URLs must use a direct PostgreSQL endpoint")
    verified_tls = production or neon or supabase
    if verified_tls and not all((host, url.username, url.password, url.database)):
        raise ValueError("Managed PostgreSQL URLs must include host, database and credentials")

    query = dict(url.query)
    if query.keys() & {"host", "port", "user", "password", "database", "dsn"}:
        raise ValueError("Put the PostgreSQL connection target and credentials in the URL authority")
    mode = query.pop("sslmode", None)
    ssl_option = query.pop("ssl", None)
    if mode is not None and ssl_option is not None:
        raise ValueError("Use only one of sslmode or ssl in PostgreSQL URLs")
    mode = mode if mode is not None else ssl_option
    binding = query.pop("channel_binding", None)
    if binding is not None and (not neon or binding not in ("require", "prefer", "disable")):
        raise ValueError("This asyncpg connection does not support the channel_binding option")

    timeout_option = query.pop("connect_timeout", None)
    if timeout_option is not None:
        if (not isinstance(timeout_option, str) or len(timeout_option) > 2
                or not timeout_option.isascii() or not timeout_option.isdecimal()):
            raise ValueError("PostgreSQL connect_timeout must be a whole number of seconds")
        timeout = int(timeout_option)
        if not 1 <= timeout <= 60:
            raise ValueError("PostgreSQL connect_timeout must be between 1 and 60 seconds")

    ca_file = query.pop("sslrootcert", None)
    args: dict[str, Any] = {"timeout": timeout}
    if verified_tls or mode == "verify-full":
        if mode not in (None, "require", "verify-ca", "verify-full"):
            raise ValueError("Managed and production PostgreSQL require verified TLS")
        if ca_file is not None and not isinstance(ca_file, str):
            raise ValueError("PostgreSQL sslrootcert must name a single CA file")
        try:
            args["ssl"] = ssl.create_default_context(cafile=None if ca_file == "system" else ca_file)
        except OSError:
            raise ValueError("Cannot load the PostgreSQL TLS trust store") from None
    elif ca_file is not None:
        raise ValueError("Use sslmode=verify-full with sslrootcert")
    elif mode is not None:
        if mode not in ("disable", "allow", "prefer", "require", "verify-ca"):
            raise ValueError("Invalid PostgreSQL sslmode")
        args["ssl"] = mode
    return url.set(query=query), args
