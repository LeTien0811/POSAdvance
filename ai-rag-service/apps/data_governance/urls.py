"""Route data_governance v1 + v1.1 (list/revisions/approve/activate)."""
from django.urls import path

from .views import (DataPolicyActivateView, DataPolicyApproveView,
                    DataPolicyDetailView, DataPolicyListView,
                    DataPolicyRejectView, DataPolicyRevisionDetailView,
                    DataPolicyRevisionListView)

urlpatterns = [
    path("data-policies", DataPolicyListView.as_view()),
    path("data-policies/<uuid:policy_id>", DataPolicyDetailView.as_view()),
    path("data-policies/<uuid:policy_id>/revisions",
         DataPolicyRevisionListView.as_view()),
    path("data-policies/<uuid:policy_id>/revisions/<int:revision_no>",
         DataPolicyRevisionDetailView.as_view()),
    path("data-policies/<uuid:policy_id>/revisions/<int:revision_no>/approve",
         DataPolicyApproveView.as_view()),
    path("data-policies/<uuid:policy_id>/revisions/<int:revision_no>/reject",
         DataPolicyRejectView.as_view()),
    path("data-policies/<uuid:policy_id>/revisions/<int:revision_no>/activate",
         DataPolicyActivateView.as_view()),
]
