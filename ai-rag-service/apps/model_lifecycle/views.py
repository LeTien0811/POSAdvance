"""API model_lifecycle (MCS-23, 29, 35–37) theo Contract v1."""
from rest_framework import serializers, status
from rest_framework.views import APIView

from apps.common.authorization import require_permission
from apps.common.responses import (data_response, list_response,
                                   parse_limit)

from .models import ModelArtifact
from .services import (activate_model, build_scorecard, create_evaluation_run,
                       create_fine_tune_run, create_model_comparison,
                       create_quantization_run, get_comparison, get_evaluation,
                       get_fine_tune_run, get_model, get_quantization_run,
                       import_model, list_comparisons, list_evaluations,
                       list_fine_tune_runs, list_models,
                       list_quantization_runs, review_model_comparison,
                       rollback_model)


class ImportModelRequestDTO(serializers.Serializer):
    family = serializers.CharField(max_length=32)
    sourceRepo = serializers.CharField(max_length=512)
    revision = serializers.CharField(max_length=256)
    artifactFormat = serializers.CharField(required=False, default="GGUF")
    sha256 = serializers.CharField(max_length=64)
    licenseName = serializers.CharField(required=False, allow_blank=True, default="")
    licenseAccepted = serializers.BooleanField()
    quantization = serializers.CharField(required=False, allow_blank=True, default="")
    storageRef = serializers.CharField(required=False, allow_blank=True, default="")
    parentArtifactId = serializers.UUIDField(required=False, allow_null=True,
                                             default=None)


class FineTuneRunRequestDTO(serializers.Serializer):
    baseArtifactId = serializers.UUIDField()
    trainDatasetVersionId = serializers.UUIDField()
    method = serializers.CharField(required=False, default="LORA")
    config = serializers.DictField(required=False, default=dict)
    resourceProfile = serializers.CharField(required=False, default="TRAIN_CPU_OFFLOAD")


class QuantizationRunRequestDTO(serializers.Serializer):
    inputArtifactId = serializers.UUIDField()
    targetFormat = serializers.CharField(required=False, default="GGUF")
    quantizationMethod = serializers.CharField(max_length=32)
    toolchainRevision = serializers.CharField(max_length=256)


class EvaluationRunRequestDTO(serializers.Serializer):
    candidateArtifactId = serializers.UUIDField()
    datasetVersionId = serializers.UUIDField()
    runType = serializers.CharField(max_length=32)
    corpusVersionId = serializers.UUIDField(required=False, allow_null=True, default=None)
    runtimeProfileId = serializers.UUIDField(required=False, allow_null=True, default=None)


class ModelComparisonRequestDTO(serializers.Serializer):
    candidateArtifactId = serializers.UUIDField()
    baselineArtifactId = serializers.UUIDField()
    datasetVersionId = serializers.UUIDField()
    qualityPolicyVersion = serializers.CharField(required=False, default="v1")


class ModelReviewRequestDTO(serializers.Serializer):
    decision = serializers.ChoiceField(choices=["APPROVE", "REJECT"])
    reason = serializers.CharField(required=False, allow_blank=True, default="")
    hardGatesPassed = serializers.BooleanField(required=False, default=False)


def _artifact_payload(artifact: ModelArtifact) -> dict:
    """Registry payload: lineage/revision/checksum/license, không storage_ref."""
    return {"modelArtifactId": str(artifact.id), "family": artifact.family,
            "status": artifact.lifecycle_status,
            "sourceRepo": artifact.source_repo,
            "sourceRevision": artifact.source_revision,
            "parentArtifactId": str(artifact.parent_artifact_id)
            if artifact.parent_artifact_id else None,
            "artifactFormat": artifact.artifact_format,
            "quantization": artifact.quantization, "sha256": artifact.sha256,
            "licenseName": artifact.license_name,
            "licenseAccepted": artifact.license_accepted,
            "createdAt": artifact.created_at.isoformat()}


def _run_payload(run, id_field, extra=None) -> dict:
    """Payload run chung cho GET list/detail v1.1."""
    payload = {id_field: str(run.id), "status": run.status,
               "jobId": str(run.job_id) if getattr(run, "job_id", None) else None,
               "createdAt": run.created_at.isoformat(),
               "updatedAt": run.updated_at.isoformat()}
    payload.update(extra or {})
    return payload


def _release_payload(release) -> dict:
    """Payload release canary/active/rollback, không tuyên bố winner."""
    return {"releaseId": str(release.id),
            "modelArtifactId": str(release.artifact_id),
            "environment": release.environment,
            "capability": release.capability, "status": release.status,
            "canaryPercent": release.canary_percent,
            "rollbackArtifactId": str(release.rollback_artifact_id)
            if release.rollback_artifact_id else None}


class ModelListView(APIView):
    """POST /api/v1/models/import và GET /api/v1/models (MCS-23)."""

    def post(self, request):
        context = require_permission(request, "machine.model.import")
        serializer = ImportModelRequestDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        artifact = import_model(
            context.subject, data["family"], data["sourceRepo"], data["revision"],
            data["artifactFormat"], data["sha256"], data["licenseName"],
            data["licenseAccepted"], data["quantization"], data["storageRef"],
            data["parentArtifactId"])
        return data_response(_artifact_payload(artifact), status.HTTP_201_CREATED)

    def get(self, request):
        require_permission(request, "machine.model.read")
        rows, next_cursor = list_models(
            request.query_params.get("family", ""),
            request.query_params.get("status", ""),
            request.query_params.get("cursor", ""), parse_limit(request))
        return list_response([_artifact_payload(a) for a in rows], request,
                             next_cursor=next_cursor)


class FineTuneRunView(APIView):
    """POST /api/v1/fine-tune-runs (MCS-35): 202 + jobId."""

    def get(self, request):
        """GET list v1.1 (BUG-007): filter/pagination, không POST-only."""
        require_permission(request, "machine.model.read")
        rows, next_cursor = list_fine_tune_runs(
            request.query_params.get("status", ""),
            request.query_params.get("baseArtifactId", ""),
            request.query_params.get("cursor", ""), parse_limit(request))
        return data_response(
            [_run_payload(r, "fineTuneRunId", {"baseArtifactId": str(r.base_artifact_id), "method": r.method, "adapterArtifactId": str(r.adapter_artifact_id) if r.adapter_artifact_id else None}) for r in rows],
            next_cursor=next_cursor)

    def post(self, request):
        context = require_permission(request, "machine.model.fine_tune")
        serializer = FineTuneRunRequestDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        run = create_fine_tune_run(context.subject, data["baseArtifactId"],
                                   data["trainDatasetVersionId"], data["method"],
                                   data["config"], data["resourceProfile"])
        return data_response({"fineTuneRunId": str(run.id),
                              "jobId": str(run.job_id), "status": run.status,
                              "statusUrl": f"/api/v1/jobs/{run.job_id}"},
                             status.HTTP_202_ACCEPTED)


class QuantizationRunView(APIView):
    """POST /api/v1/quantization-runs (MCS-36): 202 + jobId."""

    def get(self, request):
        """GET list v1.1 (BUG-007): filter/pagination, không POST-only."""
        require_permission(request, "machine.model.read")
        rows, next_cursor = list_quantization_runs(
            request.query_params.get("status", ""),
            request.query_params.get("inputArtifactId", ""),
            request.query_params.get("cursor", ""), parse_limit(request))
        return data_response(
            [_run_payload(r, "quantizationRunId", {"inputArtifactId": str(r.input_artifact_id), "quantizationMethod": r.quantization_method, "outputArtifactId": str(r.output_artifact_id) if r.output_artifact_id else None}) for r in rows],
            next_cursor=next_cursor)

    def post(self, request):
        context = require_permission(request, "machine.model.quantize")
        serializer = QuantizationRunRequestDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        run = create_quantization_run(context.subject, data["inputArtifactId"],
                                      data["targetFormat"],
                                      data["quantizationMethod"],
                                      data["toolchainRevision"])
        return data_response({"quantizationRunId": str(run.id),
                              "jobId": str(run.job_id), "status": run.status,
                              "statusUrl": f"/api/v1/jobs/{run.job_id}"},
                             status.HTTP_202_ACCEPTED)


class EvaluationRunView(APIView):
    """POST /api/v1/evaluations (MCS-29): 202 + jobId."""

    def get(self, request):
        """GET list v1.1 (BUG-007): filter/pagination, không POST-only."""
        require_permission(request, "machine.evaluation.read")
        rows, next_cursor = list_evaluations(
            request.query_params.get("status", ""),
            request.query_params.get("candidateArtifactId", ""), request.query_params.get("runType", ""),
            request.query_params.get("cursor", ""), parse_limit(request))
        return data_response(
            [_run_payload(r, "evaluationRunId", {"candidateArtifactId": str(r.candidate_artifact_id), "runType": r.run_type, "scorecard": build_scorecard(r)}) for r in rows],
            next_cursor=next_cursor)

    def post(self, request):
        context = require_permission(request, "machine.evaluation.run")
        serializer = EvaluationRunRequestDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        run = create_evaluation_run(context.subject, data["candidateArtifactId"],
                                    data["datasetVersionId"], data["runType"],
                                    data["corpusVersionId"], data["runtimeProfileId"])
        return data_response({"evaluationRunId": str(run.id),
                              "jobId": str(run.job_id), "status": run.status,
                              "statusUrl": f"/api/v1/jobs/{run.job_id}"},
                             status.HTTP_202_ACCEPTED)


class ModelComparisonView(APIView):
    """POST /api/v1/model-comparisons (MCS-37): 202."""

    def get(self, request):
        """GET list v1.1 (BUG-007): filter/pagination, không POST-only."""
        require_permission(request, "machine.model.read")
        rows, next_cursor = list_comparisons(
            request.query_params.get("status", ""),
            request.query_params.get("candidateArtifactId", ""),
            request.query_params.get("cursor", ""), parse_limit(request))
        return data_response(
            [_run_payload(r, "comparisonId", {"candidateArtifactId": str(r.candidate_artifact_id), "baselineArtifactId": str(r.baseline_artifact_id), "scorecard": r.scorecard}) for r in rows],
            next_cursor=next_cursor)

    def post(self, request):
        context = require_permission(request, "machine.model.compare")
        serializer = ModelComparisonRequestDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        comparison = create_model_comparison(
            context.subject, data["candidateArtifactId"], data["baselineArtifactId"],
            data["datasetVersionId"], data["qualityPolicyVersion"])
        return data_response({"comparisonId": str(comparison.id),
                              "status": comparison.status},
                             status.HTTP_202_ACCEPTED)


class ModelComparisonReviewView(APIView):
    """POST /api/v1/model-comparisons/{id}/reviews (MCS-37)."""

    def post(self, request, comparison_id):
        context = require_permission(request, "machine.model.approve",
                                     "model_comparison", str(comparison_id))
        serializer = ModelReviewRequestDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        review = review_model_comparison(
            context.subject, comparison_id, serializer.validated_data["decision"],
            serializer.validated_data["reason"],
            serializer.validated_data["hardGatesPassed"])
        return data_response({"reviewId": str(review.id),
                              "decision": review.decision,
                              "status": review.comparison.status})

class ActivateModelRequestDTO(serializers.Serializer):
    environment = serializers.CharField(required=False, default="PILOT")
    capability = serializers.CharField(required=False, default="TAX_QA")
    mode = serializers.ChoiceField(choices=["CANARY", "ACTIVE"],
                                   required=False, default="CANARY")
    canaryPercent = serializers.IntegerField(required=False, default=0)
    reason = serializers.CharField(required=False, allow_blank=True, default="")


class ModelDetailView(APIView):
    """GET /api/v1/models/{modelArtifactId} (v1.1)."""

    def get(self, request, artifact_id):
        require_permission(request, "machine.model.read",
                           "model_artifact", str(artifact_id))
        return data_response(_artifact_payload(get_model(artifact_id)))


class ModelActivateView(APIView):
    """POST /api/v1/models/{id}/activate (DEC-18/20): gate benchmark."""

    def post(self, request, artifact_id):
        context = require_permission(request, "machine.model.activate",
                                     "model_artifact", str(artifact_id))
        serializer = ActivateModelRequestDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        release = activate_model(context.subject, artifact_id,
                                 data["environment"], data["capability"],
                                 data["mode"], data["canaryPercent"],
                                 data["reason"])
        return data_response(_release_payload(release))


class ModelRollbackView(APIView):
    """POST /api/v1/models/{id}/rollback (DEC-18/20): gate cả target."""

    def post(self, request, artifact_id):
        context = require_permission(request, "machine.model.rollback",
                                     "model_artifact", str(artifact_id))
        release = rollback_model(context.subject, artifact_id,
                                 str(request.data.get("reason", "")))
        return data_response(_release_payload(release))


class FineTuneRunDetailView(APIView):
    """GET /api/v1/fine-tune-runs/{runId} (v1.1)."""

    def get(self, request, run_id):
        require_permission(request, "machine.model.read",
                           "fine_tune_run", str(run_id))
        run = get_fine_tune_run(run_id)
        return data_response(_run_payload(run, "fineTuneRunId", {
            "baseArtifactId": str(run.base_artifact_id), "method": run.method}))


class QuantizationRunDetailView(APIView):
    """GET /api/v1/quantization-runs/{runId} (v1.1)."""

    def get(self, request, run_id):
        require_permission(request, "machine.model.read",
                           "quantization_run", str(run_id))
        run = get_quantization_run(run_id)
        return data_response(_run_payload(run, "quantizationRunId", {
            "inputArtifactId": str(run.input_artifact_id),
            "quantizationMethod": run.quantization_method}))


class EvaluationDetailView(APIView):
    """GET /api/v1/evaluations/{runId} (v1.1) kèm scorecard."""

    def get(self, request, run_id):
        require_permission(request, "machine.evaluation.read",
                           "evaluation_run", str(run_id))
        run = get_evaluation(run_id)
        return data_response(_run_payload(run, "evaluationRunId", {
            "candidateArtifactId": str(run.candidate_artifact_id),
            "runType": run.run_type, "scorecard": build_scorecard(run)}))


class ModelComparisonDetailView(APIView):
    """GET /api/v1/model-comparisons/{comparisonId} (v1.1)."""

    def get(self, request, comparison_id):
        require_permission(request, "machine.model.read",
                           "model_comparison", str(comparison_id))
        run = get_comparison(comparison_id)
        return data_response(_run_payload(run, "comparisonId", {
            "candidateArtifactId": str(run.candidate_artifact_id),
            "baselineArtifactId": str(run.baseline_artifact_id),
            "scorecard": run.scorecard}))
