"""Ràng buộc quyết định duyệt với đúng văn bản nguồn và tập chunk nguyên văn."""
import hashlib
import json

from django.conf import settings

from .models import LegalDocumentRevision


def revision_chunk_digest(revision):
    """Fingerprint ổn định; không đưa vector, thứ tự tải trang hay trạng thái vào hash."""
    chunks = revision.chunks.order_by("ordinal", "id").values_list(
        "id", "ordinal", "section_id", "char_start", "char_end", "text_hash",
        "verbatim_text", "section__citation_label", "section__page_number")
    digest = hashlib.sha256()
    source = [str(revision.id), revision.source_sha256, revision.source_url,
              str(revision.effective_from or ""), str(revision.effective_to or "")]
    digest.update(json.dumps(source, ensure_ascii=False, separators=(",", ":")).encode())
    any_chunk = False
    for chunk_id, ordinal, section_id, start, end, text_hash, text, label, page in chunks.iterator():
        computed = hashlib.sha256(text.encode("utf-8")).hexdigest()
        if computed != text_hash:
            return None
        digest.update(json.dumps([str(chunk_id), ordinal, str(section_id or ""), start, end,
                                  computed, label or "", page], ensure_ascii=False,
                                 separators=(",", ":")).encode())
        any_chunk = True
    return digest.hexdigest() if any_chunk else None


def approved_review_digest(revision):
    """Approval cũ chưa có fingerprint không phải bằng chứng cho lần embed mới."""
    return (revision.reviews.filter(decision="APPROVE")
            .order_by("-created_at", "-id").values_list("chunk_digest", flat=True).first() or None)


def review_embedding_status(revision, digest=None):
    """READY chỉ khi cả tập chunk đã duyệt đều có vector đúng model."""
    if revision.review_status not in (LegalDocumentRevision.ReviewStatus.APPROVED,
                                      LegalDocumentRevision.ReviewStatus.PUBLISHED):
        return "NOT_APPROVED"
    approved = approved_review_digest(revision)
    current = digest if digest is not None else revision_chunk_digest(revision)
    if not approved or not current or approved != current:
        return "NOT_APPROVED"
    model = settings.EMBEDDING_MODEL.strip()
    if not model or revision.chunks.exclude(
            dense_embedding__isnull=False, embedding_model=model).exists():
        return "PENDING"
    return "READY"
