"""Schema model_lifecycle: registry, fine-tune, quantization, benchmark,
review/release (MCS-23, 29, 35–37). Module này không load model trên GPU;
inference_runtime chỉ chạy artifact đã APPROVED theo release/profile.
Baseline nghiên cứu: BGE-M3, BGE-Reranker-v2-m3, Qwen3-4B, Gemma 3 4B QAT;
chưa tuyên bố model thắng khi chưa benchmark.
"""
from django.db import models

from apps.common.models import UuidModel


class ModelArtifact(UuidModel):
    """Một artifact model có lineage, hash, license và trạng thái vòng đời."""

    class Family(models.TextChoices):
        QWEN3 = "QWEN3"
        GEMMA3 = "GEMMA3"
        BGE_M3 = "BGE_M3"
        BGE_RERANKER = "BGE_RERANKER"
        GPT_OSS = "GPT_OSS"
        OTHER = "OTHER"

    class Lifecycle(models.TextChoices):
        IMPORTED = "IMPORTED"
        BASELINE_EVALUATED = "BASELINE_EVALUATED"
        QUANTIZED = "QUANTIZED"
        QUANT_EVALUATED = "QUANT_EVALUATED"
        APPROVED = "APPROVED"
        DEPLOYED = "DEPLOYED"
        REJECTED = "REJECTED"
        RETIRED = "RETIRED"

    family = models.CharField(max_length=32, choices=Family.choices, db_index=True)
    source_repo = models.CharField(max_length=512)
    source_revision = models.CharField(max_length=256)
    parent_artifact = models.ForeignKey("self", on_delete=models.PROTECT,
                                        related_name="children",
                                        null=True, blank=True)
    artifact_format = models.CharField(max_length=32, default="GGUF")
    quantization = models.CharField(max_length=32, blank=True)
    storage_ref = models.CharField(max_length=1024, blank=True)
    sha256 = models.CharField(max_length=64, db_index=True)
    license_name = models.CharField(max_length=128, blank=True)
    license_accepted = models.BooleanField(default=False)
    lifecycle_status = models.CharField(max_length=32, choices=Lifecycle.choices,
                                        default=Lifecycle.IMPORTED, db_index=True)
    imported_by_subject = models.CharField(max_length=256)

    class Meta:
        constraints = [models.UniqueConstraint(
            fields=["source_repo", "source_revision", "sha256"],
            name="uniq_model_artifact_source")]


class BenchmarkDataset(UuidModel):
    """Bộ dữ liệu benchmark có version/hash; HOLDOUT không dùng để train/tune."""

    name = models.CharField(max_length=256)
    version = models.CharField(max_length=64)
    split = models.CharField(max_length=16, default="HOLDOUT")
    dataset_hash = models.CharField(max_length=64)
    sample_count = models.PositiveIntegerField(default=0)
    approved = models.BooleanField(default=False)
    # DEC-20: dữ liệu tenant chỉ dùng train khi có policy/permission rõ ràng.
    contains_tenant_records = models.BooleanField(default=False)
    training_policy_ref = models.CharField(max_length=512, blank=True)
    provenance_ref = models.CharField(max_length=512, blank=True)

    class Meta:
        constraints = [models.UniqueConstraint(
            fields=["name", "version", "split"], name="uniq_benchmark_dataset")]


class FineTuneRun(UuidModel):
    """Một lần fine-tune LoRA/QLoRA (MCS-35); không tự merge/deploy production."""

    class Status(models.TextChoices):
        QUEUED = "QUEUED"
        RUNNING = "RUNNING"
        SUCCEEDED = "SUCCEEDED"
        FAILED = "FAILED"
        CANCELLED = "CANCELLED"

    base_artifact = models.ForeignKey(ModelArtifact, on_delete=models.PROTECT,
                                      related_name="fine_tune_runs")
    train_dataset = models.ForeignKey(BenchmarkDataset, on_delete=models.PROTECT,
                                      related_name="fine_tune_runs")
    method = models.CharField(max_length=16, default="LORA")
    config = models.JSONField(default=dict)
    resource_profile = models.CharField(max_length=64, default="TRAIN_CPU_OFFLOAD")
    status = models.CharField(max_length=16, choices=Status.choices,
                              default=Status.QUEUED)
    adapter_artifact = models.ForeignKey(ModelArtifact, on_delete=models.PROTECT,
                                         related_name="produced_by_fine_tune",
                                         null=True, blank=True)
    job_id = models.UUIDField(null=True, blank=True)
    created_by_subject = models.CharField(max_length=256)


class QuantizationRun(UuidModel):
    """Một lần lượng tử hóa một variant (MCS-36); artifact con giữ lineage."""

    class Status(models.TextChoices):
        QUEUED = "QUEUED"
        RUNNING = "RUNNING"
        SUCCEEDED = "SUCCEEDED"
        FAILED = "FAILED"

    input_artifact = models.ForeignKey(ModelArtifact, on_delete=models.PROTECT,
                                       related_name="quantization_runs")
    target_format = models.CharField(max_length=32, default="GGUF")
    quantization_method = models.CharField(max_length=32)
    toolchain_revision = models.CharField(max_length=256)
    calibration_dataset = models.ForeignKey(
        BenchmarkDataset, on_delete=models.PROTECT, null=True, blank=True,
        related_name="quantization_runs")
    status = models.CharField(max_length=16, choices=Status.choices,
                              default=Status.QUEUED)
    output_artifact = models.ForeignKey(ModelArtifact, on_delete=models.PROTECT,
                                        related_name="produced_by_quantization",
                                        null=True, blank=True)
    job_id = models.UUIDField(null=True, blank=True)
    created_by_subject = models.CharField(max_length=256)


class EvaluationRun(UuidModel):
    """Một lần đánh giá model/RAG (MCS-29) với manifest tái lập được."""

    class RunType(models.TextChoices):
        MODEL_ONLY = "MODEL_ONLY"
        FIXED_CONTEXT_RAG = "FIXED_CONTEXT_RAG"
        E2E_RAG = "E2E_RAG"
        HARDWARE_QUANT = "HARDWARE_QUANT"

    class Status(models.TextChoices):
        QUEUED = "QUEUED"
        RUNNING = "RUNNING"
        SUCCEEDED = "SUCCEEDED"
        FAILED = "FAILED"

    candidate_artifact = models.ForeignKey(ModelArtifact, on_delete=models.PROTECT,
                                           related_name="evaluation_runs")
    baseline_artifact = models.ForeignKey(ModelArtifact, on_delete=models.PROTECT,
                                          related_name="baseline_evaluation_runs",
                                          null=True, blank=True)
    dataset = models.ForeignKey(BenchmarkDataset, on_delete=models.PROTECT,
                                related_name="evaluation_runs")
    run_type = models.CharField(max_length=32, choices=RunType.choices)
    corpus_version_id = models.UUIDField(null=True, blank=True)
    runtime_profile_id = models.UUIDField(null=True, blank=True)
    rule_bundle_version = models.PositiveIntegerField(null=True, blank=True)
    manifest = models.JSONField(default=dict)
    aggregate_metrics = models.JSONField(default=dict)
    status = models.CharField(max_length=16, choices=Status.choices,
                              default=Status.QUEUED)
    job_id = models.UUIDField(null=True, blank=True)
    created_by_subject = models.CharField(max_length=256)


class EvaluationSampleResult(UuidModel):
    """Kết quả từng mẫu benchmark để reviewer xem failure cụ thể."""

    evaluation_run = models.ForeignKey(EvaluationRun, on_delete=models.CASCADE,
                                       related_name="sample_results")
    sample_key = models.CharField(max_length=256)
    scores = models.JSONField(default=dict)
    severity = models.CharField(max_length=16, default="NONE")
    failure_note = models.TextField(blank=True)


class ModelComparison(UuidModel):
    """So sánh candidate/baseline trước phê duyệt phát hành (MCS-37)."""

    candidate_artifact = models.ForeignKey(ModelArtifact, on_delete=models.PROTECT,
                                           related_name="comparisons")
    baseline_artifact = models.ForeignKey(ModelArtifact, on_delete=models.PROTECT,
                                          related_name="baseline_comparisons")
    dataset = models.ForeignKey(BenchmarkDataset, on_delete=models.PROTECT,
                                related_name="comparisons")
    evaluation_run = models.ForeignKey(EvaluationRun, on_delete=models.PROTECT,
                                       related_name="comparisons",
                                       null=True, blank=True)
    quality_policy_version = models.CharField(max_length=32, default="v1")

    class Status(models.TextChoices):
        QUEUED = "QUEUED"
        RUNNING = "RUNNING"
        COMPLETED = "COMPLETED"
        APPROVED = "APPROVED"
        REJECTED = "REJECTED"
        FAILED = "FAILED"

    status = models.CharField(max_length=32, choices=Status.choices,
                              default=Status.QUEUED, db_index=True)
    # Scorecard chất lượng + tài nguyên do worker benchmark ghi; thiếu số liệu
    # để trống/None, không điền 0 và không tuyên bố model thắng (DEC-20).
    scorecard = models.JSONField(default=dict)
    created_by_subject = models.CharField(max_length=256)


class ModelReview(UuidModel):
    """Quyết định reviewer độc lập; hard gate fail thì không approve (MCS-37)."""

    comparison = models.ForeignKey(ModelComparison, on_delete=models.PROTECT,
                                   related_name="reviews")
    reviewer_subject = models.CharField(max_length=256)
    decision = models.CharField(max_length=16)  # APPROVE | REJECT
    reason = models.TextField(blank=True)
    hard_gates_passed = models.BooleanField(default=False)


class ModelRelease(UuidModel):
    """Phát hành model đã duyệt cho một môi trường/capability, có rollback target."""

    artifact = models.ForeignKey(ModelArtifact, on_delete=models.PROTECT,
                                 related_name="releases")
    environment = models.CharField(max_length=64, default="PILOT")
    capability = models.CharField(max_length=64, default="TAX_QA")

    class Status(models.TextChoices):
        CANARY = "CANARY"
        ACTIVE = "ACTIVE"
        SUPERSEDED = "SUPERSEDED"
        ROLLED_BACK = "ROLLED_BACK"
        RETIRED = "RETIRED"

    status = models.CharField(max_length=16, choices=Status.choices,
                              default=Status.CANARY, db_index=True)
    canary_percent = models.PositiveSmallIntegerField(default=0)
    activated_by_subject = models.CharField(max_length=256, blank=True)
    activation_reason = models.TextField(blank=True)
    previous_release = models.ForeignKey("self", on_delete=models.PROTECT,
                                         related_name="successor_releases",
                                         null=True, blank=True)
    rollback_artifact = models.ForeignKey(ModelArtifact, on_delete=models.PROTECT,
                                          related_name="rollback_releases",
                                          null=True, blank=True)
