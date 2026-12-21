"""Merchant TAX_RAG, an extractive pilot over the published shared legal corpus only."""

from dataclasses import dataclass
from datetime import date, datetime
from hashlib import sha256
import re
from urllib.parse import urlsplit

from django.conf import settings
from django.db import DatabaseError
from django.utils import timezone
from pgvector.django import CosineDistance

from apps.common.errors import MachineServiceError

from .models import EMBEDDING_DIMENSIONS, KnowledgeKind, LegalIndexRelease
from .qa_question import (
    MAX_CANDIDATES, MAX_COSINE_DISTANCE, MAX_EXCERPT,
    _embedding, _ollama_base, _pick_evidence,
)
from .services import active_release, published_chunks_as_of


_MAX_QUESTION_CHARS = 1000
_MAX_RANKED_CANDIDATES = 16
_SHA256 = re.compile(r"[0-9a-f]{64}")


def _unavailable():
    return MachineServiceError(
        "RAG_NOT_AVAILABLE", "Tra cứu có nguồn chưa sẵn sàng.", http_status=503,
    )


def _runtime_base():
    if getattr(settings, "TAX_RAG_RUNTIME_ENABLED", False) is not True:
        raise _unavailable()
    if settings.EMBEDDING_DIMENSIONS != EMBEDDING_DIMENSIONS:
        raise _unavailable()
    try:
        # Same private loopback, strict model configuration and pgvector preconditions as QA.
        # No QA revision, feature flag, or candidate queryset is reused here.
        return _ollama_base()
    except MachineServiceError as exc:
        raise _unavailable() from exc


def _shared_chunks(release, as_of):
    # Merchant isolation is intentionally stronger than overlay retrieval in this
    # pilot: never include even the caller's merchant corpus. Require explicit
    # membership in the pinned active release, not the legacy FK shortcut.
    return published_chunks_as_of(as_of, merchant_id=None).filter(
        index_memberships__release_id=release.id,
        index_memberships__release__status=LegalIndexRelease.Status.ACTIVE,
        revision__document__knowledge_kind=KnowledgeKind.LEGAL,
        revision__document__merchant_id="",
        section__isnull=False,
        dense_embedding__isnull=False,
        embedding_model=release.embedding_model,
    ).exclude(revision__source_url="").exclude(section__citation_label="")


def _checked_release(as_of):
    release = active_release()
    if (release is None or release.chunk_count <= 0
            or release.embedding_model != settings.EMBEDDING_MODEL.strip()
            or _SHA256.fullmatch(release.corpus_hash or "") is None
            or not _shared_chunks(release, as_of).exists()):
        raise _unavailable()
    return release


def tax_rag_available() -> bool:
    """Fast configuration/corpus predicate; does not infer or contact the model."""
    try:
        _runtime_base()
        _checked_release(timezone.localdate())
    except (MachineServiceError, DatabaseError):
        return False
    return True


def _safe_source_url(value):
    if not value or any(ch.isspace() or ord(ch) < 0x20 for ch in value):
        return False
    try:
        url = urlsplit(value)
        return (url.scheme in ("https", "http") and bool(url.hostname)
                and url.username is None and url.password is None)
    except ValueError:
        return False


@dataclass(frozen=True)
class _Source:
    chunk_id: str
    revision_id: str
    section_id: str
    title: str
    label: str
    source_url: str
    revision_hash: str
    text: str
    start: int

    def citation(self, exact_excerpt):
        offset = self.text.index(exact_excerpt)
        return {
            "chunkId": self.chunk_id, "documentRevisionId": self.revision_id,
            "sectionId": self.section_id, "title": self.title, "citationLabel": self.label,
            "excerpt": exact_excerpt, "sourceUrl": self.source_url,
            "charStart": self.start + offset, "charEnd": self.start + offset + len(exact_excerpt),
        }


def _source(chunk):
    revision, section, text = chunk.revision, chunk.section, chunk.verbatim_text
    if (not section or section.revision_id != revision.id or not section.citation_label.strip()
            or not revision.document.title.strip() or not _safe_source_url(revision.source_url)
            or _SHA256.fullmatch(revision.source_sha256 or "") is None
            or not text.strip() or chunk.char_end - chunk.char_start != len(text)
            or sha256(text.encode()).hexdigest() != chunk.text_hash):
        return None
    offset = chunk.char_start - section.char_start
    if offset < 0 or chunk.char_end > section.char_end or section.verbatim_text[offset:offset + len(text)] != text:
        return None
    return _Source(str(chunk.id), str(revision.id), str(section.id), revision.document.title,
                   section.citation_label, revision.source_url, revision.source_sha256, text, chunk.char_start)


def _ranked_sources(release, as_of, vector):
    rows = (_shared_chunks(release, as_of)
            .annotate(rag_distance=CosineDistance("dense_embedding", vector))
            .filter(rag_distance__lte=MAX_COSINE_DISTANCE)
            .order_by("rag_distance", "ordinal", "id")[:_MAX_RANKED_CANDIDATES])
    sources = []
    for chunk in rows:
        source = _source(chunk)
        if source is not None:
            sources.append(source)
            if len(sources) >= MAX_CANDIDATES:
                break
    return sources


def _confirm_current(release, as_of, source=None):
    current = active_release()
    if current is None or (current.id, current.corpus_hash, current.embedding_model) != (
            release.id, release.corpus_hash, release.embedding_model):
        raise _unavailable()
    if source is not None:
        row = _shared_chunks(current, as_of).filter(id=source.chunk_id).first()
        if row is None or _source(row) != source:
            raise _unavailable()


def answer_tax_rag(question: str, merchant_id: str, effective_at: date | None = None) -> dict:
    """Read-only. The caller must pass an independently verified Merchant scope.

    Pin one release ID; never send a draft, another corpus, or unverified links
    to Ollama. The model chooses one contiguous quote; it cannot provide title,
    URL, spans or freely generated prose. Revalidate after inference.
    """
    if not isinstance(merchant_id, str) or not merchant_id.strip():
        raise MachineServiceError("FORBIDDEN", "Cần phạm vi kinh doanh đã xác minh.", http_status=403)
    question = question.strip() if isinstance(question, str) else ""
    if not question or len(question) > _MAX_QUESTION_CHARS:
        raise MachineServiceError(
            "INVALID_REQUEST", f"Câu hỏi phải từ 1 đến {_MAX_QUESTION_CHARS} ký tự.", http_status=400,
        )
    if effective_at is not None and (not isinstance(effective_at, date) or isinstance(effective_at, datetime)):
        raise MachineServiceError("INVALID_REQUEST", "Ngày tra cứu không hợp lệ.", http_status=400)
    as_of = effective_at or timezone.localdate()
    base = _runtime_base()
    try:
        release = _checked_release(as_of)
        vector = _embedding(base, question)
        candidates = _ranked_sources(release, as_of, vector)
        selection = _pick_evidence(base, question, [
            {"text": source.text[:MAX_EXCERPT], "candidateIndex": i}
            for i, source in enumerate(candidates)
        ]) if candidates else None
        quote = None
        source = None
        if selection:
            extracted, selected = selection
            index = selected.get("candidateIndex")
            if (type(index) is int and 0 <= index < len(candidates)
                    and isinstance(extracted, str) and 12 <= len(extracted) <= 600
                    and extracted in candidates[index].text[:MAX_EXCERPT]):
                quote, source = extracted, candidates[index]
        _confirm_current(release, as_of, source)
    except DatabaseError as exc:
        raise _unavailable() from exc
    except MachineServiceError as exc:
        if exc.code == "LEGAL_QA_RUNTIME_UNAVAILABLE":
            raise _unavailable() from exc
        raise
    return {
        "outcome": "ANSWERED" if source is not None else "INSUFFICIENT_EVIDENCE",
        "answer": quote,
        "citations": [source.citation(quote)] if source is not None else [],
        "indexReleaseId": str(release.id),
        "corpusHash": release.corpus_hash,
    }
