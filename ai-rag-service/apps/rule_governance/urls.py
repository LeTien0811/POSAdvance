"""Route rule_governance v1 + v1.1 (GET list/detail, bundle lifecycle)."""
from django.urls import path

from .views import (ActiveRuleBundleView, RuleBundleActivateView,
                    RuleBundleDetailView, RuleBundleListView,
                    RuleBundleRollbackView, RuleDetailView, RuleListView,
                    RuleRevisionListView, RuleRevisionReviewView,
                    RuleRevisionSubmitView, RuleRevisionView)

urlpatterns = [
    path("rules", RuleListView.as_view()),
    path("rules/<uuid:rule_id>", RuleDetailView.as_view()),
    path("rules/<uuid:rule_id>/revisions", RuleRevisionListView.as_view()),
    path("rules/<uuid:rule_id>/revisions/<int:revision_no>",
         RuleRevisionView.as_view()),
    path("rules/<uuid:rule_id>/revisions/<int:revision_no>/submit",
         RuleRevisionSubmitView.as_view()),
    path("rules/<uuid:rule_id>/revisions/<int:revision_no>/reviews",
         RuleRevisionReviewView.as_view()),
    # "active" phải đứng trước <uuid:bundle_id> để không bị nuốt route.
    path("rule-bundles/active", ActiveRuleBundleView.as_view()),
    path("rule-bundles", RuleBundleListView.as_view()),
    path("rule-bundles/<uuid:bundle_id>", RuleBundleDetailView.as_view()),
    path("rule-bundles/<uuid:bundle_id>/activate",
         RuleBundleActivateView.as_view()),
    path("rule-bundles/<uuid:bundle_id>/rollback",
         RuleBundleRollbackView.as_view()),
]
