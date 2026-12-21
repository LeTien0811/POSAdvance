"""Dịch vụ legal_knowledge: nạp, duyệt, thu hồi, quan hệ, index, tìm kiếm.

Bất biến chính: chỉ revision PUBLISHED thuộc index release ACTIVE và hiệu
lực tại thời điểm hỏi mới vào retrieval/câu trả lời (KR-02, MCS-08/26/32).
Publish nội dung khác kích hoạt index: hai bước tách riêng theo Contract v1.
"""
from __future__ import annotations

import hashlib
from datetime import date

from django.db import models, transaction
from django.utils import timezone

from apps.common.errors import MachineServiceError, conflict, not_found
from apps.common.text import (ExtractionError, PdfExtractorUnavailable,
                              UnsupportedSourceFormat, extract_text, is_pdf_source)
from apps.data_governance.services import record_audit

from .models import (KnowledgeUnit, LegalChunk, LegalDocument,
                     LegalDocumentRevision, LegalIndexRelease,
                     LegalIndexReleaseChunk, LegalRelation, LegalReview,
                     LegalSection)
from .corpus_review import review_embedding_status, revision_chunk_digest
from .parser import chunk_section_verbatim, parse_legal_structure


def _sha256(raw: bytes) -> str:
    return hashlib.sha256(raw).hexdigest()


def _extract_legal_source(raw: bytes, content_type: str, filename: str) -> str:
    """Chuyển lỗi trích xuất dự kiến thành Problem Details, không trả lỗi thư viện thô."""
    try:
        text = extract_text(raw, content_type, filename)
    except PdfExtractorUnavailable as exc:
        raise MachineServiceError(
            "PDF_EXTRACTION_UNAVAILABLE",
            "Máy chủ chưa bật trích xuất PDF. Hãy dùng TXT/Markdown UTF-8 hoặc báo quản trị viên.",
            http_status=503,
        ) from exc
    except UnsupportedSourceFormat as exc:
        raise MachineServiceError(
            "UNSUPPORTED_SOURCE_FORMAT",
            "Định dạng chưa được hỗ trợ. Hãy dùng TXT, Markdown hoặc PDF có lớp chữ.",
            http_status=415,
        ) from exc
    except UnicodeDecodeError as exc:
        raise MachineServiceError(
            "SOURCE_TEXT_NOT_UTF8", "Không đọc được tệp văn bản. Hãy lưu lại với mã hóa UTF-8.",
            http_status=422,
        ) from exc
    except ExtractionError as exc:
        raise MachineServiceError(
            "SOURCE_UNREADABLE", "Không đọc được tệp PDF. Kiểm tra tệp có bị hỏng hoặc đặt mật khẩu không.",
            http_status=422,
        ) from exc
    if not text.strip():
        detail = ("PDF không có lớp chữ đọc được. Hãy dùng bản có lớp chữ hoặc OCR và kiểm tra lại với bản gốc."
                  if is_pdf_source(content_type, filename)
                  else "Tệp văn bản không có nội dung đọc được.")
        raise MachineServiceError("SOURCE_UNVERIFIED", detail, http_status=422)
    return text


@transaction.atomic
def create_legal_document(actor_subject: str, title: str, document_type: str,
                          issuing_authority: str, document_number: str,
                          source_url: str, raw: bytes, content_type: str,
                          filename: str, effective_from, effective_to,
                          knowledge_kind: str = "LEGAL",
                          merchant_id: str = "") -> LegalDocumentRevision:
    """Nạp văn bản nguồn thành revision DRAFT + section/chunk nguyên văn (MCS-05).

    Chưa duyệt thì không xuất hiện trong tìm kiếm/câu trả lời. Embedding do
    worker CPU tạo ở bước index staging, không chặn request nạp.
    """
    if effective_from and effective_to and effective_to <= effective_from:
        raise MachineServiceError("EFFECTIVE_DATE_INVALID",
                                  "Ngày hết hiệu lực phải sau ngày hiệu lực.")
    checksum = _sha256(raw)
    duplicate = bool(document_number) and LegalDocumentRevision.objects.filter(
        source_sha256=checksum,
        document__document_number=document_number).exists()
    if duplicate:
        raise conflict("LEGAL_DOCUMENT_EXISTS",
                       "Văn bản cùng số hiệu và checksum đã tồn tại.")
    text = _extract_legal_source(raw, content_type, filename)
    if knowledge_kind not in ("LEGAL", "BUSINESS_RULE", "SYSTEM", "DOCUMENT"):
        raise MachineServiceError("VALIDATION_ERROR",
                                  "knowledgeKind không thuộc enum canonical.",
                                  http_status=400)
    document = LegalDocument.objects.create(
        title=title, document_type=document_type,
        issuing_authority=issuing_authority, document_number=document_number,
        knowledge_kind=knowledge_kind, merchant_id=merchant_id or "")
    revision = LegalDocumentRevision.objects.create(
        document=document, revision_no=1, source_url=source_url,
        source_sha256=checksum, effective_from=effective_from,
        effective_to=effective_to, created_by_subject=actor_subject,
        review_status=LegalDocumentRevision.ReviewStatus.PENDING_REVIEW)
    _build_sections_and_chunks(revision, text)
    record_audit("legal_document.created", actor_subject=actor_subject,
                 resource_type="legal_document", resource_id=document.id,
                 detail={"revisionNo": 1, "checksum": checksum[:16]})
    return revision


def _build_sections_and_chunks(revision: LegalDocumentRevision, text: str) -> None:
    """Parse chương/điều/khoản/điểm/bảng + chunk nguyên văn (KR-01).

    Section/chunk giữ span [char_start, char_end) của bản gốc; chunk thuộc
    section sâu nhất chứa nó để trích dẫn đúng điều/khoản.
    """
    parsed = parse_legal_structure(text)
    if not parsed:
        raise MachineServiceError("SOURCE_UNVERIFIED",
                                  "Không trích xuất được cấu trúc văn bản.")
    created: list[LegalSection] = []
    for ordinal, node in enumerate(parsed):
        created.append(LegalSection.objects.create(
            revision=revision,
            parent=created[node.parent_index]
            if node.parent_index is not None else None,
            section_kind=node.section_kind,
            citation_label=node.citation_label, heading=node.heading,
            ordinal=ordinal, verbatim_text=node.verbatim_text,
            char_start=node.char_start, char_end=node.char_end))
    # Chunk chỉ sinh từ section lá (không có con) để tránh trùng nội dung
    # cha/con trong retrieval; span vẫn trỏ về bản gốc.
    parent_indexes = {node.parent_index for node in parsed
                      if node.parent_index is not None}
    chunks = []
    ordinal = 0
    for index, node in enumerate(parsed):
        if index in parent_indexes:
            continue
        for piece, char_start, char_end in chunk_section_verbatim(node):
            chunks.append(LegalChunk(
                revision=revision, section=created[index], ordinal=ordinal,
                verbatim_text=piece, char_start=char_start, char_end=char_end,
                text_hash=_sha256(piece.encode())))
            ordinal += 1
    LegalChunk.objects.bulk_create(chunks)


@transaction.atomic
def create_legal_revision(actor_subject: str, document_id, raw: bytes,
                          content_type: str, filename: str, source_url: str,
                          effective_from, effective_to) -> LegalDocumentRevision:
    """Tạo revision mới cho văn bản (MCS-06); bản PUBLISHED cũ vẫn phục vụ."""
    document = LegalDocument.objects.filter(id=document_id).first()
    if document is None:
        raise not_found("Không tìm thấy văn bản pháp lý.")
    if effective_from and effective_to and effective_to <= effective_from:
        raise MachineServiceError("EFFECTIVE_DATE_INVALID",
                                  "Ngày hết hiệu lực phải sau ngày hiệu lực.")
    text = _extract_legal_source(raw, content_type, filename)
    next_no = (document.revisions.order_by("-revision_no")
               .values_list("revision_no", flat=True).first() or 0) + 1
    revision = LegalDocumentRevision.objects.create(
        document=document, revision_no=next_no, source_url=source_url,
        source_sha256=_sha256(raw), effective_from=effective_from,
        effective_to=effective_to, created_by_subject=actor_subject,
        review_status=LegalDocumentRevision.ReviewStatus.PENDING_REVIEW)
    _build_sections_and_chunks(revision, text)
    record_audit("legal_document.revision_created", actor_subject=actor_subject,
                 resource_type="legal_document", resource_id=document.id,
                 detail={"revisionNo": next_no})
    return revision


@transaction.atomic
def review_legal_revision(actor_subject: str, document_id, revision_id,
                          decision: str, note: str, *, expected_chunk_digest=None,
                          owner_self_review_allowed: bool = False) -> LegalReview:
    """Duyệt publish/reject/retract revision (MCS-08, KR-02 kiểm duyệt người).

    PUBLISH chỉ công bố nội dung; index ACTIVE là bước MCS-32 riêng, nên
    revision vừa publish chưa tự vào retrieval cho tới khi index kích hoạt.
    """
    revision = LegalDocumentRevision.objects.select_for_update().filter(
        id=revision_id, document_id=document_id).first()
    if revision is None:
        raise not_found("Không tìm thấy revision văn bản.")
    own_revision = revision.created_by_subject == actor_subject
    sole_admin_exception = (own_revision and owner_self_review_allowed is True
                            and decision in ("APPROVE", "PUBLISH"))
    if own_revision and not sole_admin_exception:
        raise MachineServiceError(
            "FOUR_EYES_VIOLATION", "Người nạp không tự duyệt văn bản của mình.",
            http_status=403)
    if sole_admin_exception and not (note or "").strip():
        raise MachineServiceError("LEGAL_SELF_REVIEW_REASON_REQUIRED",
                                  "Ghi lý do khi quản trị viên duy nhất tự duyệt hoặc công bố.",
                                  http_status=422)
    # APPROVE != PUBLISH (DEC-18/24): duyệt nội dung rồi mới công bố riêng.
    expected = {
        "APPROVE": LegalDocumentRevision.ReviewStatus.PENDING_REVIEW,
        "PUBLISH": LegalDocumentRevision.ReviewStatus.APPROVED,
        "REJECT": LegalDocumentRevision.ReviewStatus.PENDING_REVIEW,
        "RETRACT": LegalDocumentRevision.ReviewStatus.RETRACTION_PENDING,
    }
    if decision not in expected or revision.review_status != expected[decision]:
        raise conflict("INVALID_REVIEW_STATE",
                       "Revision không ở trạng thái duyệt được cho quyết định này.")
    digest = ""
    if decision == "APPROVE":
        current_digest = revision_chunk_digest(revision)
        if not expected_chunk_digest or not current_digest:
            raise MachineServiceError(
                "CHUNK_REVIEW_REQUIRED", "Hãy xem các đoạn gốc và xác nhận đúng phiên bản trước khi duyệt.",
                http_status=422)
        if expected_chunk_digest != current_digest:
            raise conflict("CHUNK_REVIEW_CHANGED", "Tập đoạn gốc đã thay đổi. Hãy tải lại và đọc lại trước khi duyệt.")
        digest = current_digest
    elif decision == "PUBLISH" and review_embedding_status(revision) != "READY":
        raise conflict("LEGAL_EMBEDDINGS_PENDING", "Chỉ công bố sau khi tập đoạn đã duyệt được tạo vector đầy đủ.")
    review = LegalReview.objects.create(
        revision=revision, reviewer_subject=actor_subject,
        decision=decision, note=note or "", chunk_digest=digest)
    if decision == "APPROVE":
        revision.review_status = LegalDocumentRevision.ReviewStatus.APPROVED
    elif decision == "PUBLISH":
        revision.review_status = LegalDocumentRevision.ReviewStatus.PUBLISHED
        revision.published_at = timezone.now()
    elif decision == "REJECT":
        revision.review_status = LegalDocumentRevision.ReviewStatus.REJECTED
    else:
        revision.review_status = LegalDocumentRevision.ReviewStatus.RETRACTED
    revision.save(update_fields=["review_status", "published_at", "updated_at"])
    record_audit("legal_document.reviewed", actor_subject=actor_subject,
                 resource_type="legal_document", resource_id=document_id,
                 detail={"decision": decision, "revisionId": str(revision.id),
                         **({"chunkDigest": digest} if digest else {}),
                         **({"reviewMode": "SOLE_SYSTEM_ADMIN"} if sole_admin_exception else {})})
    return review


@transaction.atomic
def request_retraction(actor_subject: str, document_id, reason: str) -> LegalDocumentRevision:
    """Yêu cầu thu hồi văn bản (MCS-07): chờ duyệt, không hard-delete nguồn."""
    revision = (LegalDocumentRevision.objects.filter(
        document_id=document_id,
        review_status=LegalDocumentRevision.ReviewStatus.PUBLISHED)
        .order_by("-revision_no").first())
    if revision is None:
        raise not_found("Không có revision đang công bố để thu hồi.")
    revision.review_status = LegalDocumentRevision.ReviewStatus.RETRACTION_PENDING
    revision.save(update_fields=["review_status", "updated_at"])
    record_audit("legal_document.retraction_requested",
                 actor_subject=actor_subject, resource_type="legal_document",
                 resource_id=document_id, detail={"reason": reason[:200]})
    return revision


@transaction.atomic
def create_relation(actor_subject: str, document_id, from_revision_id,
                    to_revision_id, relation_type: str, effective_at,
                    source_section_id) -> LegalRelation:
    """Tạo quan hệ sửa đổi/thay thế/bãi bỏ chờ duyệt (MCS-28)."""
    if str(from_revision_id) == str(to_revision_id):
        raise MachineServiceError("INVALID_LEGAL_RELATION",
                                  "Quan hệ không trỏ về chính revision đó.")
    if relation_type not in LegalRelation.RelationType.values:
        raise MachineServiceError("INVALID_LEGAL_RELATION",
                                  "relationType không thuộc enum canonical.")
    from_revision = LegalDocumentRevision.objects.filter(
        id=from_revision_id).first()
    to_revision = LegalDocumentRevision.objects.filter(id=to_revision_id).first()
    if from_revision is None or to_revision is None:
        raise not_found("Không tìm thấy revision của quan hệ pháp lý.")
    if str(document_id) not in (str(from_revision.document_id),
                                str(to_revision.document_id)):
        raise MachineServiceError(
            "INVALID_LEGAL_RELATION",
            "Quan hệ phải gắn với văn bản trong đường dẫn.")
    if source_section_id:
        section_ok = LegalSection.objects.filter(
            id=source_section_id, revision_id=from_revision_id).exists()
        if not section_ok:
            raise MachineServiceError(
                "INVALID_LEGAL_RELATION",
                "sourceSection phải thuộc fromRevision làm chứng cứ.")
    duplicate = LegalRelation.objects.filter(
        from_revision_id=from_revision_id, to_revision_id=to_revision_id,
        relation_type=relation_type).exclude(
        status=LegalRelation.Status.REJECTED).exists()
    if duplicate:
        raise conflict("RELATION_DUPLICATE", "Quan hệ pháp lý đã tồn tại.")
    relation = LegalRelation.objects.create(
        from_revision_id=from_revision_id, to_revision_id=to_revision_id,
        relation_type=relation_type, effective_at=effective_at,
        source_section_id=source_section_id or None,
        created_by_subject=actor_subject)
    record_audit("legal_relation.created", actor_subject=actor_subject,
                 resource_type="legal_document", resource_id=document_id,
                 detail={"relationType": relation_type})
    return relation


@transaction.atomic
def build_index_release(actor_subject: str, embedding_model: str) -> LegalIndexRelease:
    """Dựng index release STAGING từ chunk của revision PUBLISHED (MCS-32).

    Embedding thật do worker CPU ghi vào chunk trước bước này; release chỉ
    gắn generation cho chunk đã có embedding, không tự sinh vector giả.
    """
    if not (embedding_model or "").strip():
        raise MachineServiceError("VALIDATION_ERROR",
                                  "embeddingModel là bắt buộc khi build index.",
                                  http_status=400)
    chunks = list(LegalChunk.objects.filter(
        revision__review_status=LegalDocumentRevision.ReviewStatus.PUBLISHED,
        dense_embedding__isnull=False,
        embedding_model=embedding_model).order_by("id"))
    corpus_hash = _sha256("".join(sorted(
        chunk.text_hash for chunk in chunks)).encode())
    release = LegalIndexRelease.objects.create(
        corpus_hash=corpus_hash, embedding_model=embedding_model,
        chunk_count=len(chunks), created_by_subject=actor_subject)
    # Membership riêng từng release: build STAGING không cướp chunk của
    # release ACTIVE, rollback giữ nguyên tập chunk lịch sử (DEC-17).
    LegalIndexReleaseChunk.objects.bulk_create([
        LegalIndexReleaseChunk(release=release, chunk=chunk)
        for chunk in chunks])
    record_audit("legal_index.release_built", actor_subject=actor_subject,
                 resource_type="legal_index_release", resource_id=release.id,
                 detail={"chunkCount": release.chunk_count})
    return release


@transaction.atomic
def activate_index_release(actor_subject: str, release_id,
                           expected_current_release_id) -> LegalIndexRelease:
    """Kích hoạt index nguyên tử bằng compare-and-swap alias (MCS-32)."""
    release = LegalIndexRelease.objects.select_for_update().filter(
        id=release_id).first()
    if release is None:
        raise not_found("Không tìm thấy index release.")
    current = (LegalIndexRelease.objects.select_for_update()
               .filter(status=LegalIndexRelease.Status.ACTIVE).first())
    current_id = str(current.id) if current else None
    expected_id = str(expected_current_release_id) if expected_current_release_id is not None else None
    if expected_id != current_id:
        raise MachineServiceError("RELEASE_VERSION_CONFLICT",
                                  "Index đang hoạt động đã thay đổi.",
                                  http_status=412)
    if release.status != LegalIndexRelease.Status.STAGING or release.chunk_count == 0:
        raise conflict("INDEX_RELEASE_NOT_READY",
                       "Index chưa sẵn sàng hoặc không có chunk đã duyệt.")
    if current is not None:
        current.status = LegalIndexRelease.Status.RETIRED
        current.save(update_fields=["status", "updated_at"])
        release.previous_release_id = current.id
    release.status = LegalIndexRelease.Status.ACTIVE
    release.activated_at = timezone.now()
    release.save(update_fields=["status", "previous_release_id",
                                "activated_at", "updated_at"])
    record_audit("legal_index.release_activated", actor_subject=actor_subject,
                 resource_type="legal_index_release", resource_id=release.id)
    return release


@transaction.atomic
def rollback_index_release(actor_subject: str, release_id) -> LegalIndexRelease:
    """Rollback về release trước, giữ nguyên citation/corpus hash lịch sử."""
    release = LegalIndexRelease.objects.select_for_update().filter(
        id=release_id, status=LegalIndexRelease.Status.ACTIVE).first()
    if release is None or not release.previous_release_id:
        raise conflict("INDEX_RELEASE_NOT_READY",
                       "Không có release trước để rollback.")
    previous = LegalIndexRelease.objects.select_for_update().get(
        id=release.previous_release_id)
    release.status = LegalIndexRelease.Status.RETIRED
    release.save(update_fields=["status", "updated_at"])
    previous.status = LegalIndexRelease.Status.ACTIVE
    previous.activated_at = timezone.now()
    previous.save(update_fields=["status", "activated_at", "updated_at"])
    record_audit("legal_index.release_rolled_back", actor_subject=actor_subject,
                 resource_type="legal_index_release", resource_id=previous.id)
    return previous


def active_release() -> LegalIndexRelease | None:
    """Index release đang phục vụ retrieval; None nghĩa là chưa sẵn sàng."""
    return LegalIndexRelease.objects.filter(
        status=LegalIndexRelease.Status.ACTIVE).order_by("-activated_at").first()


def _effective_q(prefix: str, as_of: date):
    """Điều kiện hiệu lực nửa mở [effective_from, effective_to) tại as_of."""
    return (models.Q(**{f"{prefix}effective_from__isnull": True})
            | models.Q(**{f"{prefix}effective_from__lte": as_of}),
            models.Q(**{f"{prefix}effective_to__isnull": True})
            | models.Q(**{f"{prefix}effective_to__gt": as_of}))


def published_chunks_as_of(effective_at: date | None,
                           merchant_id: str | None = None):
    """Chunk được phép truy xuất tại thời điểm hiệu lực (as-of, MCS-26).

    Cổng KR-02: chỉ revision PUBLISHED thuộc index release ACTIVE, đúng
    hiệu lực nửa mở, không bị quan hệ REPEALS/REPLACES đã PUBLISHED bãi bỏ
    tại as_of, và thuộc scope hệ thống hoặc đúng merchant yêu cầu. Draft/
    APPROVED/chưa publish không bao giờ vào context của LLM. Thiếu
    effective_at nghĩa là hôm nay, không phải mọi thời kỳ.
    """
    release = active_release()
    if release is None:
        return LegalChunk.objects.none()
    as_of = effective_at or timezone.localdate()
    scope_q = models.Q(revision__document__merchant_id="")
    if merchant_id:
        scope_q |= models.Q(revision__document__merchant_id=merchant_id)
    repealed_revision_ids = LegalRelation.objects.filter(
        status=LegalRelation.Status.PUBLISHED,
        relation_type__in=[LegalRelation.RelationType.REPEALS,
                           LegalRelation.RelationType.REPLACES],
    ).filter(models.Q(effective_at__isnull=True)
             | models.Q(effective_at__lte=as_of)
             ).values_list("to_revision_id", flat=True)
    queryset = LegalChunk.objects.filter(
        scope_q,
        models.Q(index_memberships__release_id=release.id)
        | models.Q(index_release_id=release.id),
        revision__review_status=LegalDocumentRevision.ReviewStatus.PUBLISHED,
    ).exclude(revision_id__in=repealed_revision_ids).select_related(
        "revision__document", "section")
    return queryset.filter(*_effective_q("revision__", as_of)).distinct()


def revisions_as_of(effective_at: date | None, merchant_id: str | None = None):
    """Revision PUBLISHED đúng hiệu lực tại as_of (lịch sử hiệu lực MCS-28).

    Dùng cho truy vấn as-of ở tầng quản trị; retrieval vẫn phải qua
    published_chunks_as_of (thêm cổng index ACTIVE).
    """
    as_of = effective_at or timezone.localdate()
    scope_q = models.Q(document__merchant_id="")
    if merchant_id:
        scope_q |= models.Q(document__merchant_id=merchant_id)
    return LegalDocumentRevision.objects.filter(
        scope_q,
        review_status=LegalDocumentRevision.ReviewStatus.PUBLISHED).filter(*_effective_q("", as_of)).select_related("document")


@transaction.atomic
def review_relation(actor_subject: str, document_id, relation_id,
                    decision: str, note: str = "") -> LegalRelation:
    """Duyệt quan hệ pháp lý (MCS-28): PUBLISH/REJECT, người tạo không tự duyệt.

    Quan hệ chỉ ảnh hưởng as-of/retrieval sau khi PUBLISHED; bản chờ duyệt
    không bãi bỏ/thay thế văn bản nào.
    """
    relation = LegalRelation.objects.select_for_update().filter(
        id=relation_id).filter(
        models.Q(from_revision__document_id=document_id)
        | models.Q(to_revision__document_id=document_id)).first()
    if relation is None:
        raise not_found("Không tìm thấy quan hệ pháp lý.")
    if relation.created_by_subject == actor_subject:
        raise MachineServiceError(
            "FOUR_EYES_VIOLATION", "Người tạo không tự duyệt quan hệ của mình.",
            http_status=403)
    if decision not in ("PUBLISH", "REJECT"):
        raise MachineServiceError(
            "VALIDATION_ERROR", "decision phải là PUBLISH hoặc REJECT.",
            http_status=400)
    if relation.status != LegalRelation.Status.PENDING_REVIEW:
        raise conflict("INVALID_REVIEW_STATE",
                       "Quan hệ không ở trạng thái chờ duyệt.")
    relation.status = (LegalRelation.Status.PUBLISHED if decision == "PUBLISH"
                       else LegalRelation.Status.REJECTED)
    relation.reviewed_by_subject = actor_subject
    relation.save(update_fields=["status", "reviewed_by_subject", "updated_at"])
    record_audit("legal_relation.reviewed", actor_subject=actor_subject,
                 resource_type="legal_document", resource_id=document_id,
                 detail={"relationId": str(relation.id), "decision": decision})
    return relation


@transaction.atomic
def create_knowledge_unit(actor_subject: str, unit_type: str, title: str,
                          definition: str, source_section_ids: list,
                          applicability: dict | None = None,
                          effective_from=None, effective_to=None,
                          knowledge_kind: str = "LEGAL",
                          merchant_id: str = "",
                          policy_version_ref: str = "") -> KnowledgeUnit:
    """Tạo Knowledge Unit DRAFT liên kết section nguyên văn (KR-01/KR-02).

    Unit phải trỏ về ít nhất một section nguồn; draft không vào retrieval
    cho tới khi APPROVED rồi PUBLISHED bởi người khác người tạo.
    """
    if unit_type not in KnowledgeUnit.UnitType.values:
        raise MachineServiceError("VALIDATION_ERROR",
                                  "unitType không thuộc enum canonical.",
                                  http_status=400)
    if effective_from and effective_to and effective_to <= effective_from:
        raise MachineServiceError("EFFECTIVE_DATE_INVALID",
                                  "Ngày hết hiệu lực phải sau ngày hiệu lực.")
    sections = list(LegalSection.objects.filter(
        id__in=source_section_ids or []).select_related("revision__document"))
    # Section nguồn phải cùng scope: unit hệ thống chỉ từ văn bản hệ thống,
    # unit merchant chỉ từ văn bản hệ thống hoặc của chính merchant đó.
    for section in sections:
        doc_merchant = section.revision.document.merchant_id
        if doc_merchant and doc_merchant != (merchant_id or ""):
            raise MachineServiceError(
                "LEGAL_PROVENANCE_INVALID",
                "Section nguồn thuộc tenant khác phạm vi Knowledge Unit.",
                http_status=403)
    if not sections or len(sections) != len(set(source_section_ids or [])):
        raise MachineServiceError(
            "LEGAL_PROVENANCE_INVALID",
            "Knowledge Unit cần section nguồn nguyên văn tồn tại.")
    unit = KnowledgeUnit.objects.create(
        unit_type=unit_type, knowledge_kind=knowledge_kind, title=title,
        definition=definition, applicability=applicability or {},
        policy_version_ref=policy_version_ref or "",
        effective_from=effective_from, effective_to=effective_to,
        merchant_id=merchant_id or "", created_by_subject=actor_subject)
    unit.source_sections.set(sections)
    record_audit("knowledge_unit.created", actor_subject=actor_subject,
                 resource_type="knowledge_unit", resource_id=unit.id,
                 detail={"unitType": unit_type, "sectionCount": len(sections)})
    return unit


@transaction.atomic
def review_knowledge_unit(actor_subject: str, unit_id, decision: str) -> KnowledgeUnit:
    """Duyệt Knowledge Unit: SUBMIT/APPROVE/PUBLISH/REJECT tách bước rõ ràng.

    APPROVE != PUBLISH (DEC-18/24); người tạo không tự approve/publish.
    """
    unit = KnowledgeUnit.objects.select_for_update().filter(id=unit_id).first()
    if unit is None:
        raise not_found("Không tìm thấy Knowledge Unit.")
    transitions = {
        "SUBMIT": (KnowledgeUnit.Status.DRAFT, KnowledgeUnit.Status.IN_REVIEW),
        "APPROVE": (KnowledgeUnit.Status.IN_REVIEW, KnowledgeUnit.Status.APPROVED),
        "PUBLISH": (KnowledgeUnit.Status.APPROVED, KnowledgeUnit.Status.PUBLISHED),
        "REJECT": (KnowledgeUnit.Status.IN_REVIEW, KnowledgeUnit.Status.REJECTED),
    }
    if decision not in transitions:
        raise MachineServiceError(
            "VALIDATION_ERROR",
            "decision phải là SUBMIT, APPROVE, PUBLISH hoặc REJECT.",
            http_status=400)
    if decision != "SUBMIT" and unit.created_by_subject == actor_subject:
        raise MachineServiceError(
            "FOUR_EYES_VIOLATION",
            "Người tạo không tự duyệt/công bố Knowledge Unit của mình.",
            http_status=403)
    expected, target = transitions[decision]
    if unit.status != expected:
        raise conflict("INVALID_REVIEW_STATE",
                       "Knowledge Unit không ở trạng thái cho quyết định này.")
    unit.status = target
    update_fields = ["status", "updated_at"]
    if decision in ("APPROVE", "REJECT"):
        unit.reviewed_by_subject = actor_subject
        update_fields.append("reviewed_by_subject")
    if decision == "PUBLISH":
        unit.published_by_subject = actor_subject
        update_fields.append("published_by_subject")
    unit.save(update_fields=update_fields)
    record_audit("knowledge_unit.reviewed", actor_subject=actor_subject,
                 resource_type="knowledge_unit", resource_id=unit.id,
                 detail={"decision": decision})
    return unit


def published_knowledge_units_as_of(effective_at: date | None,
                                    merchant_id: str | None = None):
    """Knowledge Unit PUBLISHED đúng hiệu lực/scope; draft bị loại (KR-02)."""
    as_of = effective_at or timezone.localdate()
    scope_q = models.Q(merchant_id="")
    if merchant_id:
        scope_q |= models.Q(merchant_id=merchant_id)
    return KnowledgeUnit.objects.filter(
        scope_q, status=KnowledgeUnit.Status.PUBLISHED).filter(
        *_effective_q("", as_of)).prefetch_related("source_sections")
