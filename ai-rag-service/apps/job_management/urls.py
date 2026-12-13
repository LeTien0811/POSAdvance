from django.urls import path

from .views import (DeadLetterListView, JobAttemptsView, JobCancelView,
                    JobDetailView, JobListView, JobReplayView, JobRetryView,
                    JobSummaryView, ObservabilityView, WorkerJobClaimView,
                    WorkerJobFailureView, WorkerJobHeartbeatView,
                    WorkerJobResultView)

urlpatterns = [
    path("jobs/summary", JobSummaryView.as_view()),
    path("jobs", JobListView.as_view()),
    path("jobs/<uuid:job_id>", JobDetailView.as_view()),
    path("jobs/<uuid:job_id>/attempts", JobAttemptsView.as_view()),
    path("jobs/<uuid:job_id>/retry", JobRetryView.as_view()),
    path("jobs/<uuid:job_id>/cancel", JobCancelView.as_view()),
    path("admin/jobs/dead-letters", DeadLetterListView.as_view()),
    path("admin/jobs/<uuid:job_id>/replay", JobReplayView.as_view()),
    path("admin/observability/ai-pipeline", ObservabilityView.as_view()),
    path("internal/worker/jobs/claim", WorkerJobClaimView.as_view()),
    path("internal/worker/jobs/<uuid:job_id>/heartbeat",
         WorkerJobHeartbeatView.as_view()),
    path("internal/worker/jobs/<uuid:job_id>/result",
         WorkerJobResultView.as_view()),
    path("internal/worker/jobs/<uuid:job_id>/failure",
         WorkerJobFailureView.as_view()),
]
