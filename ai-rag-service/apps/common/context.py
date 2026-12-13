"""Ngữ cảnh truy vết (traceId) cho mỗi request, dùng trong log và response."""
import contextvars
import uuid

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
