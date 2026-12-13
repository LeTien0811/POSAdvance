"""Lỗi chuẩn Machine Service: application/problem+json (Contract v1 mục 3).

Mọi module ném MachineServiceError với mã lỗi nghiệp vụ; handler tập trung
đây chuyển thành Problem Details, không lộ stacktrace/SQL/secret cho client.
"""
from rest_framework import status
from rest_framework.response import Response
from rest_framework.views import exception_handler as drf_exception_handler

from .context import current_trace_id


class MachineServiceError(Exception):
    """Lỗi nghiệp vụ có mã ổn định để client xử lý theo code, không theo text."""

    def __init__(self, code: str, detail: str, http_status: int = 422):
        super().__init__(detail)
        self.code = code
        self.detail = detail
        self.http_status = http_status


def conflict(code: str, detail: str) -> MachineServiceError:
    """409: trạng thái không hợp lệ, trùng mã, idempotency conflict."""
    return MachineServiceError(code, detail, status.HTTP_409_CONFLICT)


def not_found(detail: str = "Không tìm thấy tài nguyên.") -> MachineServiceError:
    """404: không có đối tượng, hoặc che tài nguyên của tenant khác."""
    return MachineServiceError("RESOURCE_NOT_FOUND", detail, status.HTTP_404_NOT_FOUND)


def forbidden(detail: str = "Không có quyền thực hiện thao tác này.") -> MachineServiceError:
    """403: đã xác thực nhưng không có quyền action/resource."""
    return MachineServiceError("FORBIDDEN", detail, status.HTTP_403_FORBIDDEN)


def problem_response(exc: MachineServiceError) -> Response:
    """Dựng body Problem Details kèm code + traceId theo Contract v1."""
    body = {
        "type": "about:blank",
        "title": exc.code,
        "status": exc.http_status,
        "detail": exc.detail,
        "code": exc.code,
        "traceId": current_trace_id(),
    }
    return Response(body, status=exc.http_status,
                    content_type="application/problem+json")


def machine_exception_handler(exc, context):
    """Handler DRF tập trung: MachineServiceError và lỗi DRF đều về problem+json."""
    if isinstance(exc, MachineServiceError):
        return problem_response(exc)
    response = drf_exception_handler(exc, context)
    if response is None:
        return None
    detail = response.data.get("detail") if isinstance(response.data, dict) else None
    code_by_status = {
        400: "VALIDATION_ERROR", 401: "AUTH_REQUIRED", 403: "FORBIDDEN",
        404: "RESOURCE_NOT_FOUND", 409: "RESOURCE_CONFLICT",
        412: "PRECONDITION_FAILED", 413: "PAYLOAD_TOO_LARGE",
        415: "UNSUPPORTED_MEDIA_TYPE", 422: "BUSINESS_RULE_VIOLATION",
        429: "QUOTA_EXCEEDED", 503: "AUTHORIZATION_UNAVAILABLE",
    }
    body = {
        "type": "about:blank",
        "title": code_by_status.get(response.status_code, "INTERNAL_ERROR"),
        "status": response.status_code,
        "detail": str(detail) if detail else "Yêu cầu không xử lý được.",
        "code": code_by_status.get(response.status_code, "INTERNAL_ERROR"),
        "traceId": current_trace_id(),
    }
    if response.status_code == 400 and isinstance(response.data, dict):
        body["errors"] = [
            {"field": field, "code": "VALIDATION_ERROR", "message": str(messages)}
            for field, messages in response.data.items() if field != "detail"
        ]
    return Response(body, status=response.status_code,
                    content_type="application/problem+json")
