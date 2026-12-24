"""Load package conveniences without importing routers during model discovery."""

from collections.abc import Callable
from importlib import import_module


def lazy_exports(package: str, service: str) -> Callable[[str], object]:
    """Expose the existing service and router aliases on first use."""
    def resolve(name: str) -> object:
        if name not in {"router", service}:
            raise AttributeError(name)
        source = "router" if name == "router" else "service"
        value = getattr(import_module(f"{package}.{source}"), name)
        setattr(import_module(package), name, value)
        return value

    return resolve
