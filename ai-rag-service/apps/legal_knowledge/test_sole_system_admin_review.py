from unittest.mock import patch

from django.test import TestCase
from django.urls import resolve
from rest_framework.test import APIRequestFactory, force_authenticate

from apps.common.authentication import KeycloakPrincipal
from apps.common.authorization import VerifiedContext, _parse_context
from apps.common.errors import MachineServiceError
from apps.data_governance.models import AuditEvent
from apps.legal_knowledge import views
from apps.legal_knowledge.corpus_review import revision_chunk_digest
from apps.legal_knowledge.models import LegalChunk, LegalIndexRelease
from apps.legal_knowledge.services import activate_index_release, create_legal_document


class SoleSystemAdminReviewTests(TestCase):
    def setUp(self):
        self.revision = create_legal_document(
            "fixture-admin", "Văn bản thử", "LEGAL", "", "", "",
            "Điều 1. Căn cứ QA.\nNghiệm thu nội dung thử.".encode(), "text/plain", "qa.txt", None, None)
        self.detail = f"/api/v1/legal-documents/{self.revision.document_id}/revisions/{self.revision.id}"
        self.digest = revision_chunk_digest(self.revision)
        self.admin = _parse_context({
            "subject": "fixture-admin", "permissions": ["machine.legal.approve"],
            "isSystemActor": True, "ownerSelfReviewAllowed": True,
        })

    def call(self, path, verb, body, contexts):
        factory = APIRequestFactory()
        request = factory.get(path, body) if verb == "get" else factory.post(
            path, body, format="json", HTTP_X_OWNER_SELF_REVIEW_ALLOWED="true")
        force_authenticate(request, user=KeycloakPrincipal(
            subject=contexts[0].subject, claims={}, bearer_token="fixture-token"))
        match = resolve(path)
        with patch.object(views, "require_permission", side_effect=contexts):
            return match.func(request, **match.kwargs)

    def decision(self, decision, context, note="Lý do kiểm thử", **kwargs):
        return self.call(self.detail + "/reviews", "post",
            {"decision": decision, "note": note, "expectedChunkDigest": self.digest, **kwargs}, [context])

    def test_http_current_sole_admin_may_approve_then_publish_only_after_vectors(self):
        detail = self.call(self.detail, "get", {"preview": "review"},
                           [VerifiedContext(subject=self.admin.subject, is_system_actor=True), self.admin])
        self.assertTrue(detail.data["data"]["ownerSelfReviewAllowed"])
        self.assertEqual(self.decision("APPROVE", self.admin, "").status_code, 422)
        self.assertEqual(self.decision("APPROVE", self.admin, expectedChunkDigest="a"*64).status_code, 409)
        self.assertEqual(self.decision("APPROVE", self.admin).status_code, 200)
        self.assertEqual(self.decision("PUBLISH", self.admin).status_code, 409)
        LegalChunk.objects.filter(revision=self.revision).update(
            dense_embedding=[0.0]*1024, embedding_model="bge-m3")
        self.assertEqual(self.decision("PUBLISH", self.admin).status_code, 200)
        self.assertEqual(AuditEvent.objects.filter(action="legal_document.reviewed",
                                                    detail__reviewMode="SOLE_SYSTEM_ADMIN").count(), 2)

    def test_without_explicit_core_flag_caller_hints_do_not_override_four_eyes(self):
        ordered_staff = _parse_context({
            "subject": "fixture-admin", "permissions": ["machine.legal.approve"], "isSystemActor": True,
        })
        self.assertEqual(self.decision("APPROVE", ordered_staff, ownerSelfReviewAllowed=True).status_code, 403)
        self.assertEqual(self.decision("REJECT", self.admin).status_code, 403)
        reviewer = VerifiedContext(subject="independent-reviewer", is_system_actor=True)
        self.assertEqual(self.decision("APPROVE", reviewer, "").status_code, 200)

    def test_activation_requires_explicit_compare_and_swap_snapshot(self):
        release = LegalIndexRelease.objects.create(corpus_hash="a"*64, chunk_count=1, embedding_model="bge-m3")
        another = LegalIndexRelease.objects.create(corpus_hash="b"*64, chunk_count=1, embedding_model="bge-m3")
        activate_index_release(self.admin.subject, release.id, None)
        endpoint = f"/api/v1/legal-index-releases/{another.id}/activate"
        self.assertEqual(self.call(endpoint, "post", {}, [self.admin]).status_code, 400)
        self.assertEqual(self.call(endpoint, "post", {"expectedCurrentReleaseId": None}, [self.admin]).status_code, 412)
        self.assertEqual(self.call(endpoint, "post", {"expectedCurrentReleaseId": str(release.id)}, [self.admin]).status_code, 200)
