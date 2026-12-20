"""Hợp đồng Problem Details cho lỗi đầu vào, không cần DB hoặc bộ đọc PDF thật."""
from types import ModuleType, SimpleNamespace
from unittest.mock import patch

from django.core.files.uploadedfile import SimpleUploadedFile
from django.test import SimpleTestCase
from rest_framework.test import APIRequestFactory, force_authenticate

from apps.common.authentication import KeycloakPrincipal
from apps.common.authorization import VerifiedContext
from apps.common.errors import MachineServiceError
from apps.common.text import ExtractionError
from apps.legal_knowledge import services, views


class LegalSourceUploadDiagnosticsTests(SimpleTestCase):
    def post_with_no_database(self, upload):
        request = APIRequestFactory().post(
            "/api/v1/legal-documents", {"file": upload, "title": "QA nguồn"}, format="multipart")
        force_authenticate(request, user=KeycloakPrincipal(
            subject="tester", claims={}, bearer_token="test-token"))
        with patch.object(views, "require_permission",
                          return_value=VerifiedContext(subject="tester", is_system_actor=True)), \
             patch.object(views, "create_legal_document", services.create_legal_document.__wrapped__):
            return views.LegalDocumentListView.as_view()(request).render()

    def assert_problem(self, response, status, code):
        self.assertEqual(response.status_code, status)
        self.assertEqual(response.headers["Content-Type"], "application/problem+json")
        self.assertEqual(response.data["code"], code)
        self.assertIn("traceId", response.data)

    def test_pdf_without_optional_parser_returns_actionable_json(self):
        upload = SimpleUploadedFile("source.pdf", b"synthetic", content_type="application/pdf")
        with patch.dict("sys.modules", {"pypdf": None}):
            response = self.post_with_no_database(upload)
        self.assert_problem(response, 503, "PDF_EXTRACTION_UNAVAILABLE")
        self.assertIn("TXT/Markdown", response.data["detail"])

    def test_pdf_without_text_returns_source_unverified(self):
        upload = SimpleUploadedFile("blank.pdf", b"synthetic", content_type="application/pdf")
        with patch.object(services, "extract_text", return_value="\n\t"):
            response = self.post_with_no_database(upload)
        self.assert_problem(response, 422, "SOURCE_UNVERIFIED")
        self.assertIn("OCR", response.data["detail"])

    def test_utf8_decode_failure_is_not_a_server_error(self):
        upload = SimpleUploadedFile("source.txt", b"\xff", content_type="text/plain")
        response = self.post_with_no_database(upload)
        self.assert_problem(response, 422, "SOURCE_TEXT_NOT_UTF8")

    def test_unknown_format_is_not_a_server_error(self):
        upload = SimpleUploadedFile("source.bin", b"abc", content_type="application/octet-stream")
        response = self.post_with_no_database(upload)
        self.assert_problem(response, 415, "UNSUPPORTED_SOURCE_FORMAT")

    def test_pdf_parser_failure_does_not_expose_exception_detail(self):
        class PdfError(Exception):
            pass

        def read_pdf(_buffer):
            raise PdfError("private parser detail")

        pdf_package = ModuleType("pypdf")
        pdf_package.PdfReader = read_pdf
        errors_module = ModuleType("pypdf.errors")
        errors_module.PyPdfError = PdfError
        upload = SimpleUploadedFile("damaged.pdf", b"synthetic", content_type="application/pdf")
        with patch.dict("sys.modules", {"pypdf": pdf_package, "pypdf.errors": errors_module}):
            response = self.post_with_no_database(upload)
        self.assert_problem(response, 422, "SOURCE_UNREADABLE")
        self.assertNotIn("private parser detail", response.content.decode())

    def test_text_preflight_retains_unicode(self):
        self.assertEqual(services._extract_legal_source(
            "Văn bản QA".encode(), "text/plain", "sample.txt"), "Văn bản QA")

    def test_revision_uses_same_error_mapping_without_writing(self):
        with patch.object(services.LegalDocument.objects, "filter") as documents, \
             patch.object(services, "extract_text", side_effect=ExtractionError("private parser detail")), \
             patch.object(services.LegalDocumentRevision.objects, "create") as create:
            documents.return_value.first.return_value = SimpleNamespace()
            with self.assertRaises(MachineServiceError) as error:
                services.create_legal_revision.__wrapped__(
                    "creator", "doc", b"synthetic", "application/pdf", "x.pdf", "", None, None)
        self.assertEqual(error.exception.code, "SOURCE_UNREADABLE")
        create.assert_not_called()
