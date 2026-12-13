"""Response envelope thống nhất data/meta.traceId (Contract v1 mục 2)."""
from rest_framework.response import Response

from .context import current_trace_id


def data_response(data, http_status: int = 200, next_cursor: str | None = None) -> Response:
    """Bọc dữ liệu thành công; không dùng data:null cho DELETE 204."""
    meta = {"traceId": current_trace_id()}
    if next_cursor:
        meta["nextCursor"] = next_cursor
    return Response({"data": data, "meta": meta}, status=http_status)


def parse_limit(request, default: int = 20, maximum: int = 100) -> int:
    """Giới hạn phân trang phía server; query ngoài allowlist bị bỏ qua."""
    try:
        value = int(request.query_params.get("limit", default))
    except (TypeError, ValueError):
        return default
    return max(1, min(value, maximum))


def list_payload(items, *, total=None, limit=20, offset=0, has_next=None):
    """Payload list canonical: data.{items,pagination} (Contract v1.1).

    Cursor list không biết total thật thì total=None (không bịa số),
    has_next suy từ nextCursor ở list_response.
    """
    if has_next is None:
        has_next = total is not None and offset + limit < total
    return {"items": list(items),
            "pagination": {"total": total, "limit": limit, "offset": offset,
                           "hasNext": bool(has_next)}}


def list_response(items, request=None, *, total=None, next_cursor=None):
    """Envelope GET list thống nhất {data:{items,pagination},meta}."""
    limit = parse_limit(request) if request is not None else len(items)
    offset = 0
    if request is not None:
        try:
            offset = max(0, int(request.query_params.get("offset", 0)))
        except (TypeError, ValueError):
            offset = 0
    return data_response(
        list_payload(items, total=total, limit=limit, offset=offset,
                     has_next=bool(next_cursor) if total is None else None),
        next_cursor=next_cursor)


def paginate_queryset(request, queryset, payload_fn):
    """Phân trang limit/offset kèm total sau scope/filter (dùng chung)."""
    limit = parse_limit(request)
    try:
        offset = max(0, int(request.query_params.get("offset", 0)))
    except (TypeError, ValueError):
        offset = 0
    total = queryset.count()
    items = [payload_fn(row) for row in queryset[offset:offset + limit]]
    return list_payload(items, total=total, limit=limit, offset=offset)
