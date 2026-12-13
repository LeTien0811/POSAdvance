"""Route model_lifecycle v1 + v1.1 GET/activate/rollback (DEC-18/20)."""
from django.urls import path

from .views import (EvaluationDetailView, EvaluationRunView,
                    FineTuneRunDetailView, FineTuneRunView, ModelActivateView,
                    ModelComparisonDetailView, ModelComparisonReviewView,
                    ModelComparisonView, ModelDetailView, ModelListView,
                    ModelRollbackView, QuantizationRunDetailView,
                    QuantizationRunView)

urlpatterns = [
    path("models/import", ModelListView.as_view()),
    path("models", ModelListView.as_view()),
    path("models/<uuid:artifact_id>", ModelDetailView.as_view()),
    path("models/<uuid:artifact_id>/activate", ModelActivateView.as_view()),
    path("models/<uuid:artifact_id>/rollback", ModelRollbackView.as_view()),
    path("fine-tune-runs", FineTuneRunView.as_view()),
    path("fine-tune-runs/<uuid:run_id>", FineTuneRunDetailView.as_view()),
    path("quantization-runs", QuantizationRunView.as_view()),
    path("quantization-runs/<uuid:run_id>", QuantizationRunDetailView.as_view()),
    path("evaluations", EvaluationRunView.as_view()),
    path("evaluations/<uuid:run_id>", EvaluationDetailView.as_view()),
    path("model-comparisons", ModelComparisonView.as_view()),
    path("model-comparisons/<uuid:comparison_id>",
         ModelComparisonDetailView.as_view()),
    path("model-comparisons/<uuid:comparison_id>/reviews",
         ModelComparisonReviewView.as_view()),
]
