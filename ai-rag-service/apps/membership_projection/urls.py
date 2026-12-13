from django.urls import path

from .views import (ProjectionDetailView, ProjectionListView,
                    ReconciliationDetailView, ReconciliationView)

urlpatterns = [
    path("internal/membership-projections", ProjectionListView.as_view()),
    path("internal/membership-projections/reconciliations",
         ReconciliationView.as_view()),
    path("internal/membership-projections/reconciliations/<uuid:run_id>",
         ReconciliationDetailView.as_view()),
    path("internal/membership-projections/<str:source>/<str:membership_id>",
         ProjectionDetailView.as_view()),
]
