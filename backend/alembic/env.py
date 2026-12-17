import asyncio
import os
import sys
from logging.config import fileConfig

from sqlalchemy import pool
from sqlalchemy.engine import Connection
from sqlalchemy.ext.asyncio import async_engine_from_config

from alembic import context

# Ensure backend root is in sys.path
BASE_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
if BASE_DIR not in sys.path:
    sys.path.insert(0, BASE_DIR)

from app.core.config import get_settings
from app.db.base import Base

# Explicitly register all domain models for migration autogenerate support
import app.modules.accounts.models  # noqa: F401
import app.modules.auth.models  # noqa: F401
import app.modules.budgets.models  # noqa: F401
import app.modules.categories.models  # noqa: F401
import app.modules.email_connections.models  # noqa: F401
import app.modules.ingestion.gmail_batches  # noqa: F401
import app.modules.ingestion.repository  # noqa: F401
import app.modules.savings_goals.models  # noqa: F401
import app.modules.recurring.models  # noqa: F401
import app.modules.settlements.models  # noqa: F401
import app.modules.split_expenses.models  # noqa: F401
import app.modules.transactions.models  # noqa: F401
import app.modules.users.models  # noqa: F401

settings = get_settings()

# this is the Alembic Config object, which provides
# access to the values within the .ini file in use.
config = context.config

# Interpret the config file for Python logging.
if config.config_file_name is not None:
    fileConfig(config.config_file_name)

# Set database connection URL dynamically from Pydantic settings
config.set_main_option("sqlalchemy.url", settings.async_database_url.replace("%", "%%"))

# Set target metadata for autogenerate support
target_metadata = Base.metadata


def run_migrations_offline() -> None:
    """Run migrations in 'offline' mode."""
    url = config.get_main_option("sqlalchemy.url")
    context.configure(
        url=url,
        target_metadata=target_metadata,
        literal_binds=True,
        dialect_opts={"paramstyle": "named"},
    )

    with context.begin_transaction():
        context.run_migrations()


def do_run_migrations(connection: Connection) -> None:
    context.configure(connection=connection, target_metadata=target_metadata)

    with context.begin_transaction():
        context.run_migrations()


async def run_async_migrations() -> None:
    """Create an async Engine and associate a connection with the context."""
    connectable = async_engine_from_config(
        config.get_section(config.config_ini_section, {}),
        prefix="sqlalchemy.",
        poolclass=pool.NullPool,
    )

    async with connectable.connect() as connection:
        await connection.run_sync(do_run_migrations)

    await connectable.dispose()


def run_migrations_online() -> None:
    """Run migrations in 'online' mode."""
    asyncio.run(run_async_migrations())


if context.is_offline_mode():
    run_migrations_offline()
else:
    run_migrations_online()
