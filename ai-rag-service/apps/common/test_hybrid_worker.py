from concurrent.futures import ThreadPoolExecutor
from unittest import TestCase
from unittest.mock import MagicMock, patch

from worker.hybrid_chat import HybridChat, trusted_url


class WorkerClientTests(TestCase):
    def test_no_plain_http_cloud_and_no_remote_ollama(self):
        with self.assertRaises(ValueError):
            trusted_url("http://cloud.example.test/worker/v1")
        with self.assertRaises(ValueError):
            trusted_url("http://192.0.2.1:11434", loopback=True)

    def test_cancelled_claim_never_calls_model_or_publishes(self):
        worker = HybridChat("https://cloud.example.test/worker/v1",
                            "https://identity.example.test/token",
                            "fixture", "fixture", "http://127.0.0.1:11434", "model")
        worker.opener.open = MagicMock()
        model_response = worker.opener.open.return_value.__enter__.return_value
        model_response.read.return_value = '{"models":[{"name":"model"}]}'
        worker.cloud = MagicMock(side_effect=[
            {}, {"request": {"requestType": "CHAT", "requestId": "a3f7961b-49f4-41eb-b9d3-66168ec455bb",
                             "prompt": "fixture", "fencingToken": 1}},
            {"cancelRequested": True}, {},
        ])
        worker.generate = MagicMock()
        with ThreadPoolExecutor(max_workers=1) as executor:
            worker.run_once(executor)
        worker.generate.assert_not_called()
        self.assertEqual(worker.cloud.call_count, 4)
        self.assertEqual(worker.cloud.call_args.args[1]["errorCode"], "CANCELLED_BY_REQUEST")

    @patch("worker.hybrid_chat.time.sleep")
    def test_result_retries_identical_fenced_payload(self, sleep):
        from urllib.error import HTTPError
        worker = HybridChat("https://cloud.example.test/worker/v1",
                            "https://identity.example.test/token",
                            "fixture", "fixture", "http://127.0.0.1:11434", "model")
        worker.cloud = MagicMock(side_effect=[HTTPError("fixture", 503, "retry", {}, None), OSError(), {"status": "COMPLETED"}])
        payload = {"fencingToken": 2, "draftAnswer": "answer", "resultHash": "fixture"}
        self.assertEqual(worker.submit_result("/ai-requests/test", payload)["status"], "COMPLETED")
        self.assertEqual(worker.cloud.call_count, 3)
        for call in worker.cloud.call_args_list:
            self.assertEqual(call.args, ("/ai-requests/test/result", payload))

    def test_cloud_refreshes_once_on_unauthorized(self):
        from urllib.error import HTTPError
        worker = HybridChat("https://cloud.example.test/worker/v1",
                            "https://identity.example.test/token",
                            "fixture", "fixture", "http://127.0.0.1:11434", "model")
        worker._cloud_once = MagicMock(side_effect=[HTTPError("fixture", 401, "expired", {}, None),
                                                   {"request": None}])
        worker.token_deadline = 123
        self.assertEqual(worker.cloud("/ai-requests/claim", {"requestTypes": ["CHAT"]}), {"request": None})
        self.assertEqual(worker.token_deadline, 0)
        self.assertEqual(worker._cloud_once.call_count, 2)
