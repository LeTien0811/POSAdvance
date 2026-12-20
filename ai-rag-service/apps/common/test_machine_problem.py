"""Kiểm hợp đồng API trên cả hai lớp DRF và định tuyến Django."""
from django.http import JsonResponse
from django.test import Client, SimpleTestCase, override_settings
from django.urls import path
from rest_framework.exceptions import NotAuthenticated, Throttled, ValidationError
from rest_framework.views import APIView

from apps.common.context import current_trace_id
from apps.common.errors import MachineServiceError

handler404 = "apps.common.errors.machine_page_not_found"
handler500 = "apps.common.errors.machine_server_error"


class ErrorFixture(APIView):
    authentication_classes = []
    permission_classes = []

    def get(self, request, kind):
        if kind == "unexpected":
            raise RuntimeError("private runtime evidence")
        if kind == "auth":
            raise NotAuthenticated("private login name")
        if kind == "throttle":
            raise Throttled(wait=3)
        if kind == "validation":
            raise ValidationError({"title": ["Bắt buộc."]})
        raise MachineServiceError("SOURCE_UNVERIFIED", "Không thấy lớp chữ.", 422)


def django_failure(_request):
    raise RuntimeError("private django detail")


def trace_echo(_request):
    one = current_trace_id()
    return JsonResponse({"traceId": one, "same": one == current_trace_id()})


urlpatterns = [
    path("api/v1/fixture/<str:kind>", ErrorFixture.as_view()),
    path("api/v1/plain-error", django_failure),
    path("api/v1/trace", trace_echo),
]


@override_settings(ROOT_URLCONF=__name__, DEBUG=False, ALLOWED_HOSTS=["testserver"])
class MachineProblemContractTests(SimpleTestCase):
    def assert_problem(self, response, http_status, code):
        self.assertEqual(response.status_code, http_status)
        self.assertEqual(response.headers["Content-Type"], "application/problem+json")
        body = response.json()
        self.assertEqual(body["status"], http_status)
        self.assertEqual(body["code"], code)
        self.assertEqual(body["traceId"], response.headers["X-Trace-Id"])
        return body

    def test_domain_and_validation_are_same_json_contract(self):
        self.assert_problem(self.client.get("/api/v1/fixture/domain"), 422, "SOURCE_UNVERIFIED")
        body = self.assert_problem(self.client.get("/api/v1/fixture/validation"), 400, "VALIDATION_ERROR")
        self.assertEqual(body["errors"][0]["field"], "title")

    def test_unexpected_drf_error_hides_detail(self):
        with self.assertLogs("apps.common.errors", level="ERROR"):
            body = self.assert_problem(self.client.get("/api/v1/fixture/unexpected"), 500, "INTERNAL_ERROR")
        self.assertNotIn("private", str(body))

    def test_django_fallback_and_missing_route_are_json_under_api(self):
        response = Client(raise_request_exception=False).get("/api/v1/plain-error")
        body = self.assert_problem(response, 500, "INTERNAL_ERROR")
        self.assertNotIn("private", str(body))
        self.assert_problem(self.client.get("/api/v1/does-not-exist"), 404, "RESOURCE_NOT_FOUND")
        self.assertNotEqual(self.client.get("/does-not-exist").headers["Content-Type"], "application/problem+json")

    def test_preserves_retry_after_header(self):
        response = self.client.get("/api/v1/fixture/throttle")
        self.assert_problem(response, 429, "QUOTA_EXCEEDED")
        self.assertEqual(response.headers["Retry-After"], "3")

    def test_trace_is_stable_within_request_and_unique_between_requests(self):
        first = self.client.get("/api/v1/trace")
        second = self.client.get("/api/v1/trace")
        self.assertTrue(first.json()["same"])
        self.assertEqual(first.json()["traceId"], first.headers["X-Trace-Id"])
        self.assertNotEqual(first.json()["traceId"], second.json()["traceId"])
