"""Schema legal_knowledge: tri thức pháp lý có kiểm duyệt (MCS-05–08, 26, 28, 32).

KR-01: Knowledge-centric RAG kết hợp chunk nguyên văn — KnowledgeUnit là đơn
vị tri thức có cấu trúc liên kết về section/chunk nguyên văn, chunk không
phải nguồn sự thật. KR-02: tri thức phải được người duyệt trước khi AI dùng;
upload/parse/embedding không phải phê duyệt. Schema KnowledgeUnit chi tiết
chưa chốt (Hybrid Knowledge Unit đang nghiên cứu) nên model dưới đây là
ứng viên tối thiểu, ghi rõ trong Matrix.
"""
from django.db import models
from pgvector.django import VectorField

from apps.common.models import UuidModel

# BGE-M3 baseline cho vector 1024 chiều; đổi model embedding phải re-index
# và tạo index release mới, không trộn generation (MCS-32).
EMBEDDING_DIMENSIONS = 1024


class KnowledgeKind(models.TextChoices):
    """Phân loại tri thức theo KR-01; Business Facts không nằm ở đây."""

    LEGAL = "LEGAL"
    BUSINESS_RULE = "BUSINESS_RULE"
    SYSTEM = "SYSTEM"
    DOCUMENT = "DOCUMENT"


class LegalDocument(UuidModel):
    """Văn bản nguồn (pháp luật/quy tắc hệ thống/mẫu) theo số hiệu + cơ quan."""

    title = models.CharField(max_length=512)
    document_type = models.CharField(max_length=64)
    issuing_authority = models.CharField(max_length=256, blank=True)
    document_number = models.CharField(max_length=128, blank=True, db_index=True)
    jurisdiction = models.CharField(max_length=64, default="VN")
    knowledge_kind = models.CharField(max_length=32, choices=KnowledgeKind.choices,
                                      default=KnowledgeKind.LEGAL)
    # Nguồn pháp luật hệ thống là dùng chung, không thuộc tenant nào; văn bản
    # merchant cung cấp không thành nguồn pháp luật hệ thống (MCS-05).
    merchant_id = models.CharField(max_length=128, blank=True, db_index=True)


class LegalDocumentRevision(UuidModel):
    """Revision bất biến của văn bản: hash gốc, hiệu lực, trạng thái duyệt."""

    class ReviewStatus(models.TextChoices):
        DRAFT = "DRAFT"
        PROCESSING = "PROCESSING"
        PENDING_REVIEW = "PENDING_REVIEW"
        # APPROVE != PUBLISH (DEC-18/24): APPROVED chưa vào retrieval.
        APPROVED = "APPROVED"
        PUBLISHED = "PUBLISHED"
        REJECTED = "REJECTED"
        RETRACTION_PENDING = "RETRACTION_PENDING"
        RETRACTED = "RETRACTED"
        ARCHIVED = "ARCHIVED"

    document = models.ForeignKey(LegalDocument, on_delete=models.PROTECT,
                                 related_name="revisions")
    revision_no = models.PositiveIntegerField()
    source_url = models.CharField(max_length=1024, blank=True)
    original_file_ref = models.CharField(max_length=512, blank=True)
    source_sha256 = models.CharField(max_length=64, db_index=True)
    issue_date = models.DateField(null=True, blank=True)
    effective_from = models.DateField(null=True, blank=True)
    effective_to = models.DateField(null=True, blank=True)
    review_status = models.CharField(max_length=32, choices=ReviewStatus.choices,
                                     default=ReviewStatus.DRAFT, db_index=True)
    created_by_subject = models.CharField(max_length=256)
    published_at = models.DateTimeField(null=True, blank=True)

    class Meta:
        constraints = [models.UniqueConstraint(
            fields=["document", "revision_no"], name="uniq_legal_revision_no")]


class LegalSection(UuidModel):
    """Cấu trúc chương/điều/khoản/điểm/bảng giữ nguyên văn + source span.

    verbatim_text là lát cắt nguyên văn của bản gốc tại [char_start, char_end)
    (KR-01); parser không viết lại nội dung. parent nối khoản/điểm về điều.
    """

    class SectionKind(models.TextChoices):
        DOCUMENT = "DOCUMENT"
        CHAPTER = "CHAPTER"
        ARTICLE = "ARTICLE"   # Điều
        CLAUSE = "CLAUSE"     # Khoản
        POINT = "POINT"       # Điểm
        TABLE = "TABLE"

    revision = models.ForeignKey(LegalDocumentRevision, on_delete=models.CASCADE,
                                 related_name="sections")
    parent = models.ForeignKey("self", on_delete=models.CASCADE,
                               related_name="children", null=True, blank=True)
    section_kind = models.CharField(max_length=16, choices=SectionKind.choices,
                                    default=SectionKind.DOCUMENT, db_index=True)
    citation_label = models.CharField(max_length=256)  # Ví dụ: Điều 5 khoản 2.
    heading = models.CharField(max_length=512, blank=True)
    ordinal = models.PositiveIntegerField()
    verbatim_text = models.TextField()
    page_number = models.PositiveIntegerField(null=True, blank=True)
    char_start = models.PositiveIntegerField(default=0)
    char_end = models.PositiveIntegerField(default=0)

    class Meta:
        ordering = ["revision_id", "ordinal"]
        constraints = [models.UniqueConstraint(
            fields=["revision", "ordinal"], name="uniq_legal_section_ordinal")]


class LegalChunk(UuidModel):
    """Chunk nguyên văn phục vụ truy xuất, truy vết về section/revision."""

    revision = models.ForeignKey(LegalDocumentRevision, on_delete=models.CASCADE,
                                 related_name="chunks")
    section = models.ForeignKey(LegalSection, on_delete=models.CASCADE,
                                related_name="chunks", null=True, blank=True)
    ordinal = models.PositiveIntegerField()
    verbatim_text = models.TextField()
    # Span nguyên văn trong bản gốc để trích dẫn kiểm chứng được (KR-01).
    char_start = models.PositiveIntegerField(default=0)
    char_end = models.PositiveIntegerField(default=0)
    text_hash = models.CharField(max_length=64, db_index=True)
    dense_embedding = VectorField(dimensions=EMBEDDING_DIMENSIONS, null=True)
    embedding_model = models.CharField(max_length=128, blank=True)
    index_release_id = models.UUIDField(null=True, blank=True, db_index=True)

    class Meta:
        ordering = ["revision_id", "ordinal"]
        constraints = [models.UniqueConstraint(
            fields=["revision", "ordinal"], name="uniq_legal_chunk_ordinal")]


class KnowledgeUnit(UuidModel):
    """Đơn vị tri thức có cấu trúc (ứng viên KR-01/KR-02, schema chưa chốt).

    Chỉ bản PUBLISHED đã duyệt, đúng scope và hiệu lực mới được dùng làm căn
    cứ trả lời. Công thức thực thi vẫn thuộc Policy Manager/module nghiệp vụ;
    unit chỉ tham chiếu phiên bản quy tắc, không tạo bản sao có thẩm quyền.
    """

    class UnitType(models.TextChoices):
        DEFINITION = "DEFINITION"
        OBLIGATION = "OBLIGATION"
        PROHIBITION = "PROHIBITION"
        CONDITION = "CONDITION"
        EXCEPTION = "EXCEPTION"
        CALCULATION_RULE = "CALCULATION_RULE"
        PROCEDURE = "PROCEDURE"
        DOCUMENT_REQUIREMENT = "DOCUMENT_REQUIREMENT"
        FIELD_MAPPING = "FIELD_MAPPING"
        SYSTEM_BEHAVIOR = "SYSTEM_BEHAVIOR"

    class Status(models.TextChoices):
        DRAFT = "DRAFT"
        IN_REVIEW = "IN_REVIEW"
        APPROVED = "APPROVED"
        PUBLISHED = "PUBLISHED"
        REJECTED = "REJECTED"
        RETRACTED = "RETRACTED"

    unit_type = models.CharField(max_length=32, choices=UnitType.choices)
    knowledge_kind = models.CharField(max_length=32, choices=KnowledgeKind.choices,
                                      default=KnowledgeKind.LEGAL)
    title = models.CharField(max_length=512)
    definition = models.TextField()
    applicability = models.JSONField(default=dict)  # conditions/exceptions ứng viên.
    policy_version_ref = models.CharField(max_length=256, blank=True)
    effective_from = models.DateField(null=True, blank=True)
    effective_to = models.DateField(null=True, blank=True)
    status = models.CharField(max_length=16, choices=Status.choices,
                              default=Status.DRAFT, db_index=True)
    # Rỗng = tri thức hệ thống dùng chung; có giá trị = chỉ tenant đó thấy.
    merchant_id = models.CharField(max_length=128, blank=True, db_index=True)
    created_by_subject = models.CharField(max_length=256)
    reviewed_by_subject = models.CharField(max_length=256, blank=True)
    published_by_subject = models.CharField(max_length=256, blank=True)
    source_sections = models.ManyToManyField(LegalSection, related_name="knowledge_units")


class LegalRelation(UuidModel):
    """Quan hệ sửa đổi/thay thế/bãi bỏ giữa revision, có chứng cứ điều khoản."""

    class RelationType(models.TextChoices):
        AMENDS = "AMENDS"
        REPLACES = "REPLACES"
        REPEALS = "REPEALS"
        REFERENCES = "REFERENCES"

    class Status(models.TextChoices):
        PENDING_REVIEW = "PENDING_REVIEW"
        PUBLISHED = "PUBLISHED"
        REJECTED = "REJECTED"

    from_revision = models.ForeignKey(LegalDocumentRevision, on_delete=models.PROTECT,
                                      related_name="outgoing_relations")
    to_revision = models.ForeignKey(LegalDocumentRevision, on_delete=models.PROTECT,
                                    related_name="incoming_relations")
    relation_type = models.CharField(max_length=16, choices=RelationType.choices)
    effective_at = models.DateField(null=True, blank=True)
    source_section = models.ForeignKey(LegalSection, on_delete=models.PROTECT,
                                       related_name="relations", null=True, blank=True)
    status = models.CharField(max_length=16, choices=Status.choices,
                              default=Status.PENDING_REVIEW, db_index=True)
    created_by_subject = models.CharField(max_length=256)
    reviewed_by_subject = models.CharField(max_length=256, blank=True)


class LegalReview(UuidModel):
    """Quyết định duyệt revision pháp lý (MCS-08), tách người nạp và người duyệt."""

    revision = models.ForeignKey(LegalDocumentRevision, on_delete=models.PROTECT,
                                 related_name="reviews")
    reviewer_subject = models.CharField(max_length=256)
    decision = models.CharField(max_length=16)  # APPROVE | PUBLISH | REJECT | RETRACT
    note = models.TextField(blank=True)
    chunk_digest = models.CharField(max_length=64, blank=True, default="")


class LegalIndexRelease(UuidModel):
    """Thế hệ chỉ mục pháp lý: staging -> active nguyên tử, rollback được (MCS-32)."""

    class Status(models.TextChoices):
        STAGING = "STAGING"
        ACTIVE = "ACTIVE"
        RETIRED = "RETIRED"

    corpus_hash = models.CharField(max_length=64)
    embedding_model = models.CharField(max_length=128)
    chunk_count = models.PositiveIntegerField(default=0)
    status = models.CharField(max_length=16, choices=Status.choices,
                              default=Status.STAGING, db_index=True)
    created_by_subject = models.CharField(max_length=256, blank=True)
    previous_release_id = models.UUIDField(null=True, blank=True)
    activated_at = models.DateTimeField(null=True, blank=True)

    class Meta:
        constraints = [models.UniqueConstraint(
            fields=["status"], condition=models.Q(status="ACTIVE"),
            name="uniq_single_active_index_release")]


class LegalIndexReleaseChunk(UuidModel):
    """Thành viên chunk của một index release (quan hệ nhiều-nhiều).

    Build release STAGING không được cướp chunk khỏi release ACTIVE đang
    phục vụ retrieval; mỗi release giữ tập chunk riêng để publish/rollback
    nguyên tử chỉ đổi trạng thái release (MCS-32, DEC-17).
    """

    release = models.ForeignKey(LegalIndexRelease, on_delete=models.CASCADE,
                                related_name="chunk_memberships")
    chunk = models.ForeignKey(LegalChunk, on_delete=models.CASCADE,
                              related_name="index_memberships")

    class Meta:
        constraints = [models.UniqueConstraint(
            fields=["release", "chunk"], name="uniq_release_chunk")]
