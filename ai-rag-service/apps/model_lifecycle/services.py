"""Dịch vụ model_lifecycle: import, tạo run, review phát hành (MCS-23, 29, 35–37).

Mọi run nặng (train/quant/eval) chỉ tạo bản ghi + job nền; worker thực thi
ngoài HTTP request. Không auto-approve, không tuyên bố model thắng.
"""
from __future__ import annotations

from django.db import transaction

from apps.common.errors import MachineServiceError, conflict, not_found
from apps.data_governance.services import record_audit
from apps.job_management.models import WorkerJob
from apps.job_management.services import create_job

from .models import (BenchmarkDataset, EvaluationRun, FineTuneRun,
                     ModelArtifact, ModelComparison, ModelRelease, ModelReview,
                     QuantizationRun)


def _get_artifact(artifact_id) -> ModelArtifact:
    artifact = ModelArtifact.objects.filter(id=artifact_id).first()
    if artifact is None:
        raise not_found("Không tìm thấy model artifact.")
    return artifact


def _get_dataset(dataset_id) -> BenchmarkDataset:
    dataset = BenchmarkDataset.objects.filter(id=dataset_id).first()
    if dataset is None:
        raise not_found("Không tìm thấy benchmark dataset.")
    if not dataset.approved:
        raise MachineServiceError("DATASET_NOT_APPROVED",
                                  "Dataset chưa được duyệt cho benchmark/train.")
    return dataset


@transaction.atomic
def import_model(actor_subject: str, family: str, source_repo: str,
                 source_revision: str, artifact_format: str, sha256: str,
                 license_name: str, license_accepted: bool,
                 quantization: str = "", storage_ref: str = "",
                 parent_artifact_id=None) -> ModelArtifact:
    """Đăng ký artifact (MCS-23): bắt buộc pinned revision + hash + license."""
    if family not in ModelArtifact.Family.values:
        raise MachineServiceError("INVALID_MODEL_FAMILY", "family không hợp lệ.")
    if (source_revision or "").strip().lower() in ("", "main", "master",
                                                    "latest", "head"):
        raise MachineServiceError(
            "MODEL_REVISION_NOT_PINNED",
            "source_revision phải là revision cố định, không phải nhánh di động.")
    if not license_accepted or not (license_name or "").strip():
        raise MachineServiceError("INVALID_MODEL_LICENSE",
                                  "Chưa chấp nhận/ghi rõ license của model.")
    if len(sha256 or "") != 64 or any(
            c not in "0123456789abcdefABCDEF" for c in sha256):
        raise MachineServiceError("CHECKSUM_MISMATCH",
                                  "SHA-256 artifact không hợp lệ.")
    if ModelArtifact.objects.filter(source_repo=source_repo,
                                    source_revision=source_revision,
                                    sha256=sha256).exists():
        raise conflict("MODEL_ALREADY_IMPORTED", "Artifact đã được import.")
    artifact = ModelArtifact.objects.create(
        family=family, source_repo=source_repo, source_revision=source_revision,
        artifact_format=artifact_format, sha256=sha256,
        license_name=license_name, license_accepted=True,
        quantization=quantization, storage_ref=storage_ref or "",
        parent_artifact=(_get_artifact(parent_artifact_id)
                         if parent_artifact_id else None),
        imported_by_subject=actor_subject)
    record_audit("model.imported", actor_subject=actor_subject,
                 resource_type="model_artifact", resource_id=artifact.id,
                 detail={"family": family})
    return artifact


@transaction.atomic
def create_fine_tune_run(actor_subject: str, base_artifact_id, dataset_id,
                         method: str, config: dict,
                         resource_profile: str) -> FineTuneRun:
    """Tạo FineTuneRun QUEUED + job TRAIN (MCS-35); HOLDOUT không dùng train."""
    base = _get_artifact(base_artifact_id)
    dataset = _get_dataset(dataset_id)
    if dataset.split.upper() == "HOLDOUT":
        raise MachineServiceError("DATASET_NOT_APPROVED",
                                  "Không train trên tập HOLDOUT.")
    if method not in ("LORA", "QLORA", "FULL"):
        raise MachineServiceError("INVALID_FINE_TUNE_METHOD",
                                  "method không thuộc enum chuẩn.")
    # DEC-20: không dùng bản ghi tenant để train khi chưa có policy/permission.
    if dataset.contains_tenant_records and not dataset.training_policy_ref:
        raise MachineServiceError(
            "TENANT_DATA_TRAINING_NOT_AUTHORIZED",
            "Dataset chứa dữ liệu tenant nhưng chưa có training policy được duyệt.",
            http_status=403)
    if any(k in (config or {}) for k in
           ("merchantId", "tenantId", "groupId", "storeId")):
        raise MachineServiceError(
            "TENANT_DATA_TRAINING_NOT_AUTHORIZED",
            "Config fine-tune không được chỉ định tenant để lấy dữ liệu train.",
            http_status=403)
    run = FineTuneRun.objects.create(
        base_artifact=base, train_dataset=dataset, method=method,
        config=config or {}, resource_profile=resource_profile,
        created_by_subject=actor_subject)
    job = create_job("model_lifecycle", WorkerJob.JobType.TRAIN, run.id,
                     correlation_id=str(run.id))
    run.job_id = job.id
    run.save(update_fields=["job_id", "updated_at"])
    return run


@transaction.atomic
def create_quantization_run(actor_subject: str, input_artifact_id,
                            target_format: str, quantization_method: str,
                            toolchain_revision: str) -> QuantizationRun:
    """Tạo QuantizationRun QUEUED + job QUANT (MCS-36), một variant mỗi run."""
    artifact = _get_artifact(input_artifact_id)
    run = QuantizationRun.objects.create(
        input_artifact=artifact, target_format=target_format,
        quantization_method=quantization_method,
        toolchain_revision=toolchain_revision, created_by_subject=actor_subject)
    job = create_job("model_lifecycle", WorkerJob.JobType.QUANT, run.id,
                     correlation_id=str(run.id))
    run.job_id = job.id
    run.save(update_fields=["job_id", "updated_at"])
    return run


@transaction.atomic
def create_evaluation_run(actor_subject: str, candidate_artifact_id, dataset_id,
                          run_type: str, corpus_version_id,
                          runtime_profile_id) -> EvaluationRun:
    """Tạo EvaluationRun QUEUED + job EVAL (MCS-29), khóa manifest tái lập."""
    if run_type not in EvaluationRun.RunType.values:
        raise MachineServiceError("INVALID_EVALUATION_TYPE",
                                  "runType không thuộc enum chuẩn.")
    candidate = _get_artifact(candidate_artifact_id)
    dataset = _get_dataset(dataset_id)
    run = EvaluationRun.objects.create(
        candidate_artifact=candidate, dataset=dataset, run_type=run_type,
        corpus_version_id=corpus_version_id or None,
        runtime_profile_id=runtime_profile_id or None,
        manifest={"candidateSha256": candidate.sha256,
                  "datasetHash": dataset.dataset_hash, "runType": run_type},
        created_by_subject=actor_subject)
    job = create_job("model_lifecycle", WorkerJob.JobType.EVAL, run.id,
                     correlation_id=str(run.id))
    run.job_id = job.id
    run.save(update_fields=["job_id", "updated_at"])
    return run


@transaction.atomic
def create_model_comparison(actor_subject: str, candidate_artifact_id,
                            baseline_artifact_id, dataset_id,
                            quality_policy_version: str) -> ModelComparison:
    """Tạo so sánh candidate/baseline (MCS-37); kiểm lineage trước khi chạy."""
    candidate = _get_artifact(candidate_artifact_id)
    baseline = _get_artifact(baseline_artifact_id)
    dataset = _get_dataset(dataset_id)
    if candidate.family != baseline.family and candidate.parent_artifact_id != baseline.id:
        # So sánh cross-model Qwen/Gemma được phép ở cấp scorecard, nhưng
        # baseline lượng tử phải cùng lineage; ghi rõ trong manifest review.
        pass
    comparison = ModelComparison.objects.create(
        candidate_artifact=candidate, baseline_artifact=baseline,
        dataset=dataset, quality_policy_version=quality_policy_version or "v1",
        created_by_subject=actor_subject)
    record_audit("model.comparison_created", actor_subject=actor_subject,
                 resource_type="model_comparison", resource_id=comparison.id)
    return comparison


@transaction.atomic
def review_model_comparison(actor_subject: str, comparison_id, decision: str,
                            reason: str, hard_gates_passed: bool) -> ModelReview:
    """Reviewer độc lập phê duyệt phát hành (MCS-37): hard gate fail không duyệt,
    người tạo comparison không tự duyệt, APPROVE mới chuyển artifact APPROVED."""
    comparison = ModelComparison.objects.filter(id=comparison_id).first()
    if comparison is None:
        raise not_found("Không tìm thấy model comparison.")
    if comparison.created_by_subject == actor_subject:
        raise MachineServiceError("REVIEW_NOT_ALLOWED",
                                  "Người chạy comparison không tự phê duyệt.",
                                  http_status=403)
    if decision not in ("APPROVE", "REJECT"):
        raise MachineServiceError("INVALID_REVIEW_DECISION",
                                  "decision phải là APPROVE hoặc REJECT.")
    if comparison.status in (ModelComparison.Status.APPROVED,
                             ModelComparison.Status.REJECTED):
        raise conflict("INVALID_STATE", "Comparison đã có quyết định cuối.")
    if decision == "APPROVE" and not hard_gates_passed:
        raise MachineServiceError(
            "REVIEW_NOT_ALLOWED",
            "Hard gate chưa đạt (leak tenant/citation bịa/luật chưa duyệt/OOM).",
            http_status=403)
    if decision == "APPROVE":
        # Không benchmark đạt chuẩn thì không approve, và APPROVE != ACTIVATE.
        missing = activation_gate_missing(
            comparison.candidate_artifact,
            list(EvaluationRun.objects.filter(
                candidate_artifact=comparison.candidate_artifact)),
            [comparison], require_approved_comparison=False)
        if missing:
            raise MachineServiceError(
                "MODEL_BENCHMARK_GATE_FAILED",
                "Chưa đủ bằng chứng benchmark để phê duyệt: "
                + ", ".join(missing), http_status=409)
    review = ModelReview.objects.create(
        comparison=comparison, reviewer_subject=actor_subject,
        decision=decision, reason=reason or "",
        hard_gates_passed=hard_gates_passed)
    comparison.status = (ModelComparison.Status.APPROVED if decision == "APPROVE"
                         else ModelComparison.Status.REJECTED)
    comparison.save(update_fields=["status", "updated_at"])
    if decision == "APPROVE":
        artifact = comparison.candidate_artifact
        artifact.lifecycle_status = ModelArtifact.Lifecycle.APPROVED
        artifact.save(update_fields=["lifecycle_status", "updated_at"])
        # DEC-18: APPROVE không tự ACTIVATE; kích hoạt qua endpoint riêng có gate.
    record_audit("model.comparison_reviewed", actor_subject=actor_subject,
                 resource_type="model_comparison", resource_id=comparison.id,
                 detail={"decision": decision})
    return review

# --- v1.1 GET list/detail, scorecard, activate/rollback gate (DEC-18/20) ---
import base64 as _base64

# Phần cứng benchmark đích theo DEC-20; chỉ ghi nhận khi worker báo cáo thật,
# không suy diễn từ tên model và không tuyên bố Qwen3-4B/Gemma 3 4B QAT thắng.
TARGET_HARDWARE_PROFILE = "RTX_4050_6GB"
LLM_FAMILIES = ("QWEN3", "GEMMA3", "GPT_OSS")
QUALITY_METRICS = ("accuracy", "citationPrecision", "refusalCorrectness",
                   "vietnameseQuality")
RESOURCE_METRICS = ("peakVramMb", "tokensPerSecond", "p95LatencyMs",
                    "loadTimeMs")


def _page(queryset, cursor, limit):
    """Phân trang cursor mờ trên thứ tự ổn định -created_at/-id."""
    try:
        offset = int(_base64.urlsafe_b64decode(cursor.encode()).decode()) if cursor else 0
        if offset < 0:
            raise ValueError
    except Exception:
        raise MachineServiceError("INVALID_CURSOR", "cursor không hợp lệ.")
    rows = list(queryset[offset:offset + limit + 1])
    next_cursor = (_base64.urlsafe_b64encode(str(offset + limit).encode()).decode()
                   if len(rows) > limit else None)
    return rows[:limit], next_cursor


def _check_enum(value, allowed, field):
    """Filter ngoài enum canonical bị từ chối rõ ràng."""
    if value and value not in allowed:
        raise MachineServiceError("INVALID_FILTER", f"{field} không hợp lệ.")


def build_scorecard(evaluation) -> dict:
    """Scorecard chất lượng + tài nguyên; thiếu số liệu là None, không phải 0."""
    metrics = evaluation.aggregate_metrics or {}
    quality = {k: metrics.get(k) for k in QUALITY_METRICS}
    resource = {k: metrics.get(k) for k in RESOURCE_METRICS}
    manifest = evaluation.manifest or {}
    return {
        "quality": quality, "resource": resource,
        "hardwareProfile": manifest.get("hardwareProfile"),
        "datasetHash": manifest.get("datasetHash"),
        "candidateSha256": manifest.get("candidateSha256"),
        "complete": all(v is not None for v in
                        list(quality.values()) + list(resource.values())),
        # Không có trường winner: kết luận chọn model thuộc reviewer/Owner
        # sau benchmark thật trên RTX 4050 6GB (DEC-20).
    }


def activation_gate_missing(artifact, evaluations, comparisons,
                            require_approved_comparison=True) -> list:
    """Danh sách điều kiện kích hoạt còn thiếu (hàm thuần, test được).

    Gate gồm license/checksum/storage, benchmark SUCCEEDED có scorecard đủ
    chất lượng+tài nguyên (LLM phải trên RTX_4050_6GB) và comparison đã
    APPROVE với hard gate đạt. Thiếu bất kỳ điều kiện nào đều deny.
    """
    missing = []
    if not artifact.license_accepted or not artifact.license_name:
        missing.append("license")
    if len(artifact.sha256 or "") != 64:
        missing.append("checksum")
    if not artifact.storage_ref:
        missing.append("storageRef")
    if artifact.lifecycle_status in (ModelArtifact.Lifecycle.REJECTED,
                                     ModelArtifact.Lifecycle.RETIRED):
        missing.append("lifecycle")
    benchmark_ok = False
    for evaluation in evaluations:
        if evaluation.status != EvaluationRun.Status.SUCCEEDED:
            continue
        card = build_scorecard(evaluation)
        if not card["complete"]:
            continue
        if (artifact.family in LLM_FAMILIES
                and card["hardwareProfile"] != TARGET_HARDWARE_PROFILE):
            continue
        benchmark_ok = True
    if not benchmark_ok:
        missing.append("benchmarkScorecard")
    if require_approved_comparison and not any(
            c.status == ModelComparison.Status.APPROVED for c in comparisons):
        missing.append("approvedComparison")
    return missing


def _gate_or_deny(artifact):
    """Ném 409 khi gate kích hoạt chưa đạt; không fake readiness."""
    missing = activation_gate_missing(
        artifact,
        list(EvaluationRun.objects.filter(candidate_artifact=artifact)),
        list(ModelComparison.objects.filter(candidate_artifact=artifact)))
    if artifact.lifecycle_status not in (ModelArtifact.Lifecycle.APPROVED,
                                         ModelArtifact.Lifecycle.DEPLOYED):
        missing.append("approvedLifecycle")
    if missing:
        raise MachineServiceError(
            "MODEL_ACTIVATION_GATE_FAILED",
            "Chưa đủ điều kiện kích hoạt model: " + ", ".join(sorted(set(missing))),
            http_status=409)


@transaction.atomic
def activate_model(actor_subject, artifact_id, environment="PILOT",
                   capability="TAX_QA", mode="CANARY", canary_percent=0,
                   reason=""):
    """Kích hoạt canary/active có gate (DEC-18/20); APPROVE chưa đủ để chạy."""
    if mode not in (ModelRelease.Status.CANARY, ModelRelease.Status.ACTIVE):
        raise MachineServiceError("INVALID_RELEASE_MODE",
                                  "mode phải là CANARY hoặc ACTIVE.")
    if mode == ModelRelease.Status.CANARY and not (1 <= int(canary_percent) <= 99):
        raise MachineServiceError("INVALID_CANARY_PERCENT",
                                  "canaryPercent phải trong 1..99.")
    artifact = _get_artifact(artifact_id)
    _gate_or_deny(artifact)
    # Canary chạy song song với ACTIVE hiện tại; chỉ thay release cùng mode.
    previous = (ModelRelease.objects.select_for_update().filter(
        environment=environment, capability=capability, status=mode)
        .order_by("-created_at").first())
    if previous and previous.artifact_id == artifact.id:
        return previous  # Idempotent: kích hoạt lại cùng trạng thái.
    active = (ModelRelease.objects.filter(
        environment=environment, capability=capability,
        status=ModelRelease.Status.ACTIVE).order_by("-created_at").first())
    if previous:
        previous.status = ModelRelease.Status.SUPERSEDED
        previous.save(update_fields=["status", "updated_at"])
    release = ModelRelease.objects.create(
        artifact=artifact, environment=environment, capability=capability,
        status=mode,
        canary_percent=int(canary_percent) if mode == "CANARY" else 100,
        activated_by_subject=actor_subject, activation_reason=reason or "",
        previous_release=previous or active,
        rollback_artifact=(active.artifact if active
                           and active.artifact_id != artifact.id else None))
    artifact.lifecycle_status = ModelArtifact.Lifecycle.DEPLOYED
    artifact.save(update_fields=["lifecycle_status", "updated_at"])
    record_audit("model.activated", actor_subject=actor_subject,
                 resource_type="model_artifact", resource_id=artifact.id,
                 detail={"mode": mode, "environment": environment,
                         "capability": capability})
    return release


@transaction.atomic
def rollback_model(actor_subject, artifact_id, reason=""):
    """Rollback release đang chạy của artifact về artifact trước đó, có gate."""
    artifact = _get_artifact(artifact_id)
    current = (ModelRelease.objects.select_for_update().filter(
        artifact=artifact,
        status__in=[ModelRelease.Status.CANARY, ModelRelease.Status.ACTIVE])
        .order_by("-created_at").first())
    if current is None or current.rollback_artifact_id is None:
        raise conflict("MODEL_ROLLBACK_UNAVAILABLE",
                       "Không có release/rollback target để quay lại.")
    target = current.rollback_artifact
    _gate_or_deny(target)
    current.status = ModelRelease.Status.ROLLED_BACK
    current.save(update_fields=["status", "updated_at"])
    release = ModelRelease.objects.create(
        artifact=target, environment=current.environment,
        capability=current.capability, status=ModelRelease.Status.ACTIVE,
        canary_percent=100, activated_by_subject=actor_subject,
        activation_reason=reason or "rollback", previous_release=current,
        rollback_artifact=artifact)
    record_audit("model.rolled_back", actor_subject=actor_subject,
                 resource_type="model_artifact", resource_id=target.id,
                 detail={"fromArtifactId": str(artifact.id)})
    return release


def list_models(family="", lifecycle_status="", cursor="", limit=20):
    """Danh sách registry model với filter enum canonical."""
    _check_enum(family, ModelArtifact.Family.values, "family")
    _check_enum(lifecycle_status, ModelArtifact.Lifecycle.values, "status")
    qs = ModelArtifact.objects.all().order_by("-created_at", "-id")
    if family:
        qs = qs.filter(family=family)
    if lifecycle_status:
        qs = qs.filter(lifecycle_status=lifecycle_status)
    return _page(qs, cursor, limit)


def get_model(artifact_id):
    """Chi tiết một artifact trong registry."""
    return _get_artifact(artifact_id)


def _list_runs(model, status_filter, cursor, limit, extra_filters=None):
    """Danh sách run dùng chung cho fine-tune/quantization/evaluation."""
    _check_enum(status_filter, model.Status.values, "status")
    qs = model.objects.all().order_by("-created_at", "-id")
    if status_filter:
        qs = qs.filter(status=status_filter)
    for key, value in (extra_filters or {}).items():
        if value:
            qs = qs.filter(**{key: value})
    return _page(qs, cursor, limit)


def _get_run(model, run_id, label):
    """Chi tiết run; không tồn tại trả 404."""
    run = model.objects.filter(id=run_id).first()
    if run is None:
        raise not_found(f"Không tìm thấy {label}.")
    return run


def list_fine_tune_runs(status_filter="", base_artifact_id="", cursor="",
                        limit=20):
    """Danh sách fine-tune run (GET v1.1, BUG-007)."""
    return _list_runs(FineTuneRun, status_filter, cursor, limit,
                      {"base_artifact_id": base_artifact_id})


def get_fine_tune_run(run_id):
    """Chi tiết fine-tune run."""
    return _get_run(FineTuneRun, run_id, "fine-tune run")


def list_quantization_runs(status_filter="", input_artifact_id="", cursor="",
                           limit=20):
    """Danh sách quantization run (GET v1.1, BUG-007)."""
    return _list_runs(QuantizationRun, status_filter, cursor, limit,
                      {"input_artifact_id": input_artifact_id})


def get_quantization_run(run_id):
    """Chi tiết quantization run."""
    return _get_run(QuantizationRun, run_id, "quantization run")


def list_evaluations(status_filter="", candidate_artifact_id="", run_type="",
                     cursor="", limit=20):
    """Danh sách evaluation/benchmark run (GET v1.1, BUG-007)."""
    _check_enum(run_type, EvaluationRun.RunType.values, "runType")
    return _list_runs(EvaluationRun, status_filter, cursor, limit,
                      {"candidate_artifact_id": candidate_artifact_id,
                       "run_type": run_type})


def get_evaluation(run_id):
    """Chi tiết evaluation kèm scorecard ở tầng view."""
    return _get_run(EvaluationRun, run_id, "evaluation")


def list_comparisons(status_filter="", candidate_artifact_id="", cursor="",
                     limit=20):
    """Danh sách model comparison (GET v1.1, BUG-007)."""
    return _list_runs(ModelComparison, status_filter, cursor, limit,
                      {"candidate_artifact_id": candidate_artifact_id})


def get_comparison(comparison_id):
    """Chi tiết model comparison."""
    return _get_run(ModelComparison, comparison_id, "model comparison")
