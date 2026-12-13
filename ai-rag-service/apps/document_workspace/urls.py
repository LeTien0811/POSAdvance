"""Route document_workspace v1 + v1.1 GET/download (DEC-18, BUG-007)."""
from django.urls import path

from .views import (DocumentDeletionView, DocumentDetailView,
                    DocumentDownloadView, DocumentListView,
                    DocumentPurgeRunView, DocumentRevisionDetailView,
                    DocumentRevisionView, TaxDraftDetailView, TaxDraftView)

urlpatterns = [
    path("documents", DocumentListView.as_view()),
    path("documents/<uuid:document_id>", DocumentDetailView.as_view()),
    path("documents/<uuid:document_id>/download",
         DocumentDownloadView.as_view()),
    path("documents/<uuid:document_id>/revisions", DocumentRevisionView.as_view()),
    path("documents/<uuid:document_id>/revisions/<int:revision_no>",
         DocumentRevisionDetailView.as_view()),
    path("documents/<uuid:document_id>/deletion-requests",
         DocumentDeletionView.as_view()),
    path("tax-drafts", TaxDraftView.as_view()),
    path("tax-drafts/<uuid:tax_draft_id>", TaxDraftDetailView.as_view()),
    path("admin/document-purge-runs/<uuid:run_id>", DocumentPurgeRunView.as_view()),
]
