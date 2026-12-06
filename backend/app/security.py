import hmac

from fastapi import Header, HTTPException, status

from .config import settings


def require_api_key(x_api_key: str | None = Header(default=None, alias="X-API-Key")) -> None:
    configured = settings.api_key
    if settings.requires_explicit_api_key and configured == "development-only-change-this-key":
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail="Server API key is not configured",
        )

    if not x_api_key or not configured:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid or missing API key",
        )

    supplied_bytes = x_api_key.encode("utf-8")
    configured_bytes = configured.encode("utf-8")
    if not hmac.compare_digest(supplied_bytes, configured_bytes):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid or missing API key",
        )
