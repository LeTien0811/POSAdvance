"""Chuẩn bị vector QA local cho đúng nội dung đã duyệt; không công bố hay kích hoạt release."""
import json
import math
import re
from dataclasses import dataclass
from uuid import UUID
from urllib.parse import urlsplit
from urllib.request import HTTPRedirectHandler, ProxyHandler, Request, build_opener

from django.conf import settings
from django.core.management.base import BaseCommand, CommandError
from django.db import connection, transaction

from apps.legal_knowledge.corpus_review import approved_review_digest, revision_chunk_digest
from apps.legal_knowledge.models import (
    EMBEDDING_DIMENSIONS, LegalChunk, LegalDocumentRevision,
)


_APPROVED_STATES = (LegalDocumentRevision.ReviewStatus.APPROVED,
                    LegalDocumentRevision.ReviewStatus.PUBLISHED)


@dataclass(frozen=True)
class _ApprovedChunk:
    chunk_id: UUID
    revision_id: UUID
    review_digest: str
    text_hash: str
    verbatim_text: str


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
        revision__review_status__in=_APPROVED_STATES,
        revision__document__merchant_id="",
        dense_embedding__isnull=True,
        index_memberships__isnull=True,
        index_release_id__isnull=True,  # Legacy membership marker.
    ).exclude(verbatim_text__regex=r"^\s*$")


def _matching_digest(revision):
    if revision.review_status not in _APPROVED_STATES:
        return None
    approved = approved_review_digest(revision)
    if not approved or not re.fullmatch(r"[0-9a-f]{64}", approved):
        return None
    return approved if approved == revision_chunk_digest(revision) else None


def _candidate_revisions():
    # Clear default model ordering; otherwise DISTINCT can return duplicate IDs.
    ids = _eligible().order_by().values("revision_id").distinct()
    return LegalDocumentRevision.objects.filter(
        id__in=ids, review_status__in=_APPROVED_STATES, document__merchant_id="",
    ).order_by("id").iterator(chunk_size=100)


def _approved_chunks(revision):
    digest = _matching_digest(revision)
    if not digest:
        return None
    return digest, _eligible().filter(revision_id=revision.id).order_by("id")


def _select_candidates(limit):
    rows = []
    for revision in _candidate_revisions():
        trusted = _approved_chunks(revision)
        if not trusted:
            continue
        digest, chunks = trusted
        for chunk_id, text_hash, text in chunks.values_list(
                "id", "text_hash", "verbatim_text")[:limit - len(rows)]:
            rows.append(_ApprovedChunk(chunk_id, revision.id, digest, text_hash, text))
        if len(rows) == limit:
            break
    return rows


def _write_batch(batch, model):
    # Transactions do not span network calls. A separate process may change
    # revision state, source spans, or vector/release membership while Ollama runs.
    updated = 0
    with transaction.atomic():
        for revision_id in sorted({row.revision_id for row, _vector in batch}):
            locked = LegalDocumentRevision.objects.select_for_update(of=("self",)).filter(
                id=revision_id, review_status__in=_APPROVED_STATES,
                document__merchant_id="",
            ).first()
            digest = _matching_digest(locked) if locked is not None else None
            if not digest:
                continue
            for row, vector in batch:
                if row.revision_id != revision_id or row.review_digest != digest:
                    continue
                updated += _eligible().filter(
                    id=row.chunk_id, revision_id=revision_id,
                    text_hash=row.text_hash, verbatim_text=row.verbatim_text,
                ).update(dense_embedding=vector, embedding_model=model)
    return updated


class Command(BaseCommand):
    help = "Đếm (mặc định) hoặc chuẩn bị embedding đã duyệt của corpus pháp lý dùng chung QA trên Ollama loopback."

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
        if not options["apply"]:
            count = 0
            for revision in _candidate_revisions():
                trusted = _approved_chunks(revision)
                if trusted:
                    count += trusted[1].count()
            self.stdout.write(f"Xem trước: {count} chunk APPROVED/PUBLISHED có bằng chứng duyệt, "
                              f"nội dung chung, chưa có vector/release; tối đa {limit} chunk mỗi lượt ghi.")
            return
        if settings.EMBEDDING_PROVIDER != "ollama" or not settings.EMBEDDING_MODEL.strip():
            raise CommandError("Cần cấu hình nhà cung cấp Ollama và tên model embedding.")
        if settings.EMBEDDING_DIMENSIONS != EMBEDDING_DIMENSIONS:
            raise CommandError("Số chiều embedding không khớp schema hiện tại.")
        base = _loopback_ollama(settings.OLLAMA_BASE_URL)
        opener = build_opener(ProxyHandler({}), _NoRedirect())
        model = settings.EMBEDDING_MODEL.strip()
        rows = _select_candidates(limit)
        updated = 0
        for start in range(0, len(rows), 8):
            batch = [(row, _embed(base, model, row.verbatim_text, opener))
                     for row in rows[start:start + 8]]
            updated += _write_batch(batch, model)
        self.stdout.write(self.style.SUCCESS(f"Đã ghi embedding cho {updated}/{len(rows)} chunk; chưa công bố hoặc tạo/kích hoạt index."))
