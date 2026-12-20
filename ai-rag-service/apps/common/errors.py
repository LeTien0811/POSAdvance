"""Lỗi chuẩn Machine Service: application/problem+json (Contract v1 mục 3).

Mọi module ném MachineServiceError với mã lỗi nghiệp vụ; handler tập trung
đây chuyển thành Problem Details, không lộ stacktrace/SQL/secret cho client.
"""
import logging

from django.http import JsonResponse
from django.views import defaults
from rest_framework import status
from rest_framework.response import Response
from rest_framework.views import exception_handler as drf_exception_handler, set_rollback

from .context import current_trace_id

logger = logging.getLogger(__name__)
PROBLEM_CONTENT_TYPE = "application/problem+json"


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


def problem_body(code: str, detail: str, http_status: int) -> dict:
    """Cùng một cấu trúc cho cả lỗi DRF và lỗi tại bộ định tuyến Django."""
    return {
        "type": "about:blank",
        "title": code,
        "status": http_status,
        "detail": detail,
        "code": code,
        "traceId": current_trace_id(),
    }


def problem_response(exc: MachineServiceError) -> Response:
    return Response(problem_body(exc.code, exc.detail, exc.http_status),
                    status=exc.http_status, content_type=PROBLEM_CONTENT_TYPE)


_STATUS_CODES = {
    400: ("VALIDATION_ERROR", "Vui lòng kiểm tra thông tin đã nhập."),
    401: ("AUTH_REQUIRED", "Vui lòng đăng nhập lại."),
    403: ("FORBIDDEN", "Bạn không có quyền thực hiện thao tác này."),
    404: ("RESOURCE_NOT_FOUND", "Không tìm thấy tài nguyên."),
    405: ("METHOD_NOT_ALLOWED", "Thao tác này chưa được hỗ trợ."),
    406: ("NOT_ACCEPTABLE", "Định dạng phản hồi không được hỗ trợ."),
    409: ("RESOURCE_CONFLICT", "Dữ liệu đã thay đổi. Hãy tải lại và kiểm tra."),
    412: ("PRECONDITION_FAILED", "Điều kiện thao tác chưa được đáp ứng."),
    413: ("PAYLOAD_TOO_LARGE", "Tệp hoặc yêu cầu vượt giới hạn cho phép."),
    415: ("UNSUPPORTED_MEDIA_TYPE", "Định dạng tệp hoặc yêu cầu không được hỗ trợ."),
    422: ("BUSINESS_RULE_VIOLATION", "Yêu cầu chưa đáp ứng quy tắc xử lý."),
    429: ("QUOTA_EXCEEDED", "Bạn gửi quá nhiều yêu cầu. Hãy chờ một lúc."),
    503: ("SERVICE_UNAVAILABLE", "Dịch vụ chưa sẵn sàng. Hãy thử lại sau."),
}
_INTERNAL = ("INTERNAL_ERROR", "Hệ thống chưa xử lý được yêu cầu. Hãy gửi mã hỗ trợ nếu lỗi lặp lại.")


def _status_problem(http_status: int) -> dict:
    code, detail = _STATUS_CODES.get(http_status, _INTERNAL)
    return problem_body(code, detail, http_status)


def machine_exception_handler(exc, context):
    """Lỗi phía client có code ổn định; lỗi không dự kiến chỉ lộ mã hỗ trợ."""
    if isinstance(exc, MachineServiceError):
        set_rollback()
        return problem_response(exc)
    response = drf_exception_handler(exc, context)
    if response is None:
        set_rollback()
        body = _status_problem(500)
        logger.error("Machine API unhandled failure traceId=%s", body["traceId"],
                     exc_info=(type(exc), exc, exc.__traceback__))
        return Response(body, status=500, content_type=PROBLEM_CONTENT_TYPE)

    body = _status_problem(response.status_code)
    if response.status_code == 400 and isinstance(response.data, dict):
        body["errors"] = [
            {"field": field, "code": "VALIDATION_ERROR", "message": str(messages)}
            for field, messages in response.data.items() if field != "detail"
        ]
    # Giữ WWW-Authenticate, Retry-After và các header do DRF đặt.
    response.data = body
    response.content_type = PROBLEM_CONTENT_TYPE
    return response


def _django_problem(request, http_status, fallback, exception=None):
    if request.path_info.startswith("/api/v1/"):
        return JsonResponse(_status_problem(http_status), status=http_status,
                            content_type=PROBLEM_CONTENT_TYPE)
    if exception is None:
        return fallback(request)
    return fallback(request, exception=exception)


def machine_bad_request(request, exception):
    return _django_problem(request, 400, defaults.bad_request, exception)


def machine_permission_denied(request, exception):
    return _django_problem(request, 403, defaults.permission_denied, exception)


def machine_page_not_found(request, exception):
    return _django_problem(request, 404, defaults.page_not_found, exception)


def machine_server_error(request):
    return _django_problem(request, 500, defaults.server_error)
