"""URL gốc Machine Service: prefix service-local /api/v1 (Contract v1 mục 1).
Gateway có thể map URL public khác, Django không ghép hai prefix."""
from django.urls import include, path

urlpatterns = [
    path("api/v1/", include("apps.rule_governance.urls")),
    path("api/v1/", include("apps.legal_knowledge.urls")),
    path("api/v1/", include("apps.ai_orchestration.urls")),
    path("api/v1/", include("apps.model_lifecycle.urls")),
    path("api/v1/", include("apps.inference_runtime.urls")),
    path("api/v1/", include("apps.job_management.urls")),
    path("api/v1/", include("apps.membership_projection.urls")),
    path("api/v1/", include("apps.document_workspace.urls")),
    path("api/v1/", include("apps.conversation.urls")),
    path("api/v1/", include("apps.data_governance.urls")),
]

# Lỗi phát sinh trước khi vào DRF (routing/middleware) cũng trả đúng envelope.
handler400 = "apps.common.errors.machine_bad_request"
handler403 = "apps.common.errors.machine_permission_denied"
handler404 = "apps.common.errors.machine_page_not_found"
handler500 = "apps.common.errors.machine_server_error"
