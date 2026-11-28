import secrets
from fastapi import Header, HTTPException, status
from app.core.config import get_settings


async def require_jarvis_token(authorization: str | None = Header(default=None)) -> None:
    configured = get_settings().jarvis_access_token
    if not configured:
        raise HTTPException(status_code=503, detail="JARVIS_ACCESS_TOKEN n'est pas configuré.")
    scheme, _, supplied = (authorization or "").partition(" ")
    if scheme.lower() != "bearer" or not supplied or not secrets.compare_digest(supplied, configured):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Jeton d'accès invalide.",
            headers={"WWW-Authenticate": "Bearer"},
        )
