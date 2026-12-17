"""Xác minh danh tính Keycloak JWT cho DRF. Fail-closed khi có bất kỳ lỗi.

JWT chỉ chứng minh danh tính (identity). Quyền theo action/resource/tenant
do Gateway/Authorization quyết định và được kiểm lại qua authorization.py;
claim trong JWT không bao giờ được dùng làm nguồn cấp quyền tenant.
Giữ lại từ ứng viên vòng trước (rag/auth/keycloak.py) vì phù hợp đặc tả.
"""
from __future__ import annotations

from dataclasses import dataclass

from django.conf import settings
from rest_framework import authentication, exceptions


@dataclass
class KeycloakPrincipal:
    """Danh tính đã xác minh; bearer_token chỉ để gọi Authorization, không log."""

    subject: str
    claims: dict
    bearer_token: str

    @property
    def is_authenticated(self):  # Tương thích permission mặc định của DRF.
        return True


_jwks_client = None


def _get_jwks_client():
    """Tạo JWKS client lười biếng để import module không cần mạng."""
    global _jwks_client
    if _jwks_client is None:
        import jwt  # PyJWT

        _jwks_client = jwt.PyJWKClient(settings.KEYCLOAK_JWKS_URL)
    return _jwks_client


def verify_keycloak_jwt(token: str) -> dict:
    """Trả claims đã xác minh chữ ký/iss/aud/exp/sub, hoặc ném 401."""
    if not (settings.KEYCLOAK_ISSUER and settings.KEYCLOAK_AUDIENCE
            and settings.KEYCLOAK_JWKS_URL):
        raise exceptions.AuthenticationFailed("Chưa cấu hình xác minh Keycloak")
    import jwt

    try:
        signing_key = _get_jwks_client().get_signing_key_from_jwt(token)
        claims = jwt.decode(
            token, signing_key.key, algorithms=["RS256", "ES256"],
            audience=settings.KEYCLOAK_AUDIENCE,
            issuer=settings.KEYCLOAK_ISSUER,
            options={"require": ["exp", "iss", "aud", "sub"]},
        )
    except Exception as exc:
        raise exceptions.AuthenticationFailed("Token không hợp lệ hoặc đã hết hạn") from exc
    if not claims.get("sub"):
        raise exceptions.AuthenticationFailed("Token thiếu subject")
    return claims


class KeycloakJWTAuthentication(authentication.BaseAuthentication):
    """Authentication DRF: chỉ nhận Bearer JWT đã xác minh qua JWKS."""

    keyword = "Bearer"

    def authenticate_header(self, request):
        return "Bearer"

    def authenticate(self, request):
        header = authentication.get_authorization_header(request).decode("utf-8", "ignore")
        if not header.startswith("Bearer "):
            return None  # Không có token: permission IsAuthenticated sẽ từ chối.
        token = header[len("Bearer "):].strip()
        claims = verify_keycloak_jwt(token)
        return (KeycloakPrincipal(subject=claims["sub"], claims=claims,
                                  bearer_token=token), token)
