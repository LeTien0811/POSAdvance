"""Route legal_knowledge v1 + v1.1 (GET list/detail, review, build, KU)."""
from django.urls import path

from .views import (IndexReleaseActivateView, IndexReleaseDetailView,
                    IndexReleaseListView, IndexReleaseRollbackView,
                    KnowledgeUnitListView, KnowledgeUnitReviewView,
                    LegalDocumentDetailView, LegalDocumentListView,
                    LegalRelationReviewView, LegalRelationView,
                    LegalRevisionChunkListView, LegalRevisionDetailView, LegalRevisionListView,
                    LegalRevisionReviewView, LegalSearchView, PublicLegalSearchView)

urlpatterns = [
    path("legal-documents", LegalDocumentListView.as_view()),
    path("legal-documents/<uuid:document_id>", LegalDocumentDetailView.as_view()),
    path("legal-documents/<uuid:document_id>/revisions",
         LegalRevisionListView.as_view()),
    path("legal-documents/<uuid:document_id>/revisions/<uuid:revision_id>",
         LegalRevisionDetailView.as_view()),
    path("legal-documents/<uuid:document_id>/revisions/<uuid:revision_id>/chunks",
         LegalRevisionChunkListView.as_view()),
    path("legal-documents/<uuid:document_id>/revisions/<uuid:revision_id>/reviews",
         LegalRevisionReviewView.as_view()),
    path("legal-documents/<uuid:document_id>/relations",
         LegalRelationView.as_view()),
    path("legal-documents/<uuid:document_id>/relations/<uuid:relation_id>/reviews",
         LegalRelationReviewView.as_view()),
    path("knowledge-units", KnowledgeUnitListView.as_view()),
    path("knowledge-units/<uuid:unit_id>/reviews",
         KnowledgeUnitReviewView.as_view()),
    path("legal-search", LegalSearchView.as_view()),
    path("public/legal-search", PublicLegalSearchView.as_view()),
    path("legal-index-releases", IndexReleaseListView.as_view()),
    path("legal-index-releases/<uuid:release_id>",
         IndexReleaseDetailView.as_view()),
    path("legal-index-releases/<uuid:release_id>/activate",
         IndexReleaseActivateView.as_view()),
    path("legal-index-releases/<uuid:release_id>/rollback",
         IndexReleaseRollbackView.as_view()),
]
