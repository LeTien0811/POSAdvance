"""Ngữ cảnh truy vết (traceId) cho mỗi request, dùng trong log và response."""
import contextvars
import uuid
from contextlib import contextmanager

_trace_id: contextvars.ContextVar[str] = contextvars.ContextVar(
    "machine_trace_id", default="")


def new_trace_id() -> str:
    """Sinh traceId mới và gắn vào ngữ cảnh hiện tại."""
    value = str(uuid.uuid4())
    _trace_id.set(value)
    return value


def current_trace_id() -> str:
    """Lấy traceId hiện tại; sinh mới nếu chưa có (ví dụ worker nội bộ)."""
    return _trace_id.get() or new_trace_id()


@contextmanager
def request_trace():
    """Giữ đúng một trace cho mỗi request, không tái sử dụng trace trên thread cũ."""
    value = str(uuid.uuid4())
    token = _trace_id.set(value)
    try:
        yield value
    finally:
        _trace_id.reset(token)


class MachineTraceMiddleware:
    def __init__(self, get_response):
        self.get_response = get_response

    def __call__(self, request):
        if not request.path_info.startswith("/api/v1/"):
            return self.get_response(request)
        with request_trace() as trace_id:
            response = self.get_response(request)
            response["X-Trace-Id"] = trace_id
            return response
