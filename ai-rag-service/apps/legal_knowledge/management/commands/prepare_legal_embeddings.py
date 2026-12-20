"""Chuẩn bị vector QA local cho corpus công bố; không tạo hay kích hoạt release."""
import json
import math
import re
from urllib.parse import urlsplit
from urllib.request import HTTPRedirectHandler, ProxyHandler, Request, build_opener

from django.conf import settings
from django.core.management.base import BaseCommand, CommandError
from django.db import connection, transaction

from apps.legal_knowledge.models import EMBEDDING_DIMENSIONS, LegalChunk, LegalDocumentRevision


class _NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def _loopback_ollama(raw_url):
    uri = urlsplit(raw_url)
    if (uri.scheme not in {"http", "https"} or uri.hostname not in {"127.0.0.1", "::1", "localhost"}
            or uri.username or uri.password or uri.path not in {"", "/"} or uri.query or uri.fragment):
        raise CommandError("Chỉ cho phép Ollama loopback, không gửi văn bản tới máy chủ bên ngoài.")
    return raw_url.rstrip("/")


def _require_qa_database(vendor, db, expected):
    name = str(db.get("NAME") or "")
    if (vendor != "postgresql" or not expected or name != expected
            or db.get("HOST") not in {"127.0.0.1", "::1", "localhost"}
            or not re.search(r"(?:^|[_-])qa(?:[_-]|$)", name, re.IGNORECASE)):
        raise CommandError("Chỉ chạy trên PostgreSQL QA loopback; --qa-database phải khớp tên có nhãn qa.")


def _validated_vector(payload):
    vector = payload.get("embedding") if isinstance(payload, dict) else None
    try:
        valid = (isinstance(vector, list) and len(vector) == EMBEDDING_DIMENSIONS
                 and all(type(value) in (int, float) and math.isfinite(value) for value in vector)
                 and any(vector))
    except OverflowError:
        valid = False
    if not valid:
        raise CommandError(f"Embedding không hợp lệ: cần vector khác 0 với {EMBEDDING_DIMENSIONS} chiều hữu hạn.")
    return vector


def _embed(base, model, text, opener):
    request = Request(f"{base}/api/embeddings", method="POST",
                      data=json.dumps({"model": model, "prompt": text}).encode(),
                      headers={"Content-Type": "application/json"})
    try:
        with opener.open(request, timeout=30) as response:
            data = json.loads(response.read(128 * 1024))
    except (OSError, ValueError) as exc:
        raise CommandError("Ollama local không trả embedding hợp lệ; không ghi nhóm đang xử lý.") from exc
    return _validated_vector(data)


def _eligible():
    return LegalChunk.objects.filter(
        revision__review_status=LegalDocumentRevision.ReviewStatus.PUBLISHED,
        revision__document__merchant_id="",
        dense_embedding__isnull=True,
        index_memberships__isnull=True,
    ).exclude(verbatim_text="")


class Command(BaseCommand):
    help = "Đếm (mặc định) hoặc chuẩn bị embedding corpus pháp lý public QA trên Ollama loopback."

    def add_arguments(self, parser):
        parser.add_argument("--qa-database", required=True)
        parser.add_argument("--limit", type=int, default=50)
        parser.add_argument("--apply", action="store_true",
                            help="Ghi vector còn thiếu; không kích hoạt index hoặc công bố tài liệu.")

    def handle(self, *args, **options):
        _require_qa_database(connection.vendor, connection.settings_dict, options["qa_database"])
        limit = options["limit"]
        if not 1 <= limit <= 250:
            raise CommandError("--limit phải từ 1 đến 250.")
        candidates = _eligible()
        if not options["apply"]:
            self.stdout.write(f"Xem trước: {candidates.count()} chunk PUBLISHED, nội dung chung, chưa có vector/release.")
            return
        if settings.EMBEDDING_PROVIDER != "ollama" or not settings.EMBEDDING_MODEL.strip():
            raise CommandError("Cần cấu hình nhà cung cấp Ollama và tên model embedding.")
        if settings.EMBEDDING_DIMENSIONS != EMBEDDING_DIMENSIONS:
            raise CommandError("Số chiều embedding không khớp schema hiện tại.")
        base = _loopback_ollama(settings.OLLAMA_BASE_URL)
        opener = build_opener(ProxyHandler({}), _NoRedirect())
        model = settings.EMBEDDING_MODEL.strip()
        rows = list(candidates.order_by("id").values_list("id", "text_hash", "verbatim_text")[:limit])
        updated = 0
        for start in range(0, len(rows), 8):
            batch = [(chunk_id, digest, _embed(base, model, text, opener))
                     for chunk_id, digest, text in rows[start:start + 8]]
            with transaction.atomic():
                for chunk_id, digest, vector in batch:
                    # Kiểm lại trạng thái và hash sau khi Ollama trả, không ghi đè vector lịch sử.
                    updated += _eligible().filter(id=chunk_id, text_hash=digest).update(
                        dense_embedding=vector, embedding_model=model)
        self.stdout.write(self.style.SUCCESS(f"Đã ghi embedding cho {updated}/{len(rows)} chunk; chưa tạo/kích hoạt index."))
