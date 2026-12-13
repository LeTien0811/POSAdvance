from django.urls import path

from .views import (AiRequestCancelView, AiRequestDetailView, AiRequestListView,
                    AiRequestResultView, AiRequestVerificationView, OutboxOpsView,
                    WorkerAiClaimView, WorkerAiHeartbeatView, WorkerAiResultView)

urlpatterns = [
    path("ai/requests", AiRequestListView.as_view()),
    path("ai/requests/<uuid:request_id>", AiRequestDetailView.as_view()),
    path("ai/requests/<uuid:request_id>/result", AiRequestResultView.as_view()),
    path("ai/requests/<uuid:request_id>/cancel", AiRequestCancelView.as_view()),
    path("ai/requests/<uuid:request_id>/verification",
         AiRequestVerificationView.as_view()),
    path("internal/ai/outbox-events", OutboxOpsView.as_view()),
    path("internal/worker/ai-requests/claim", WorkerAiClaimView.as_view()),
    path("internal/worker/ai-requests/<uuid:request_id>/heartbeat",
         WorkerAiHeartbeatView.as_view()),
    path("internal/worker/ai-requests/<uuid:request_id>/result",
         WorkerAiResultView.as_view()),
]
