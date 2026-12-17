from concurrent.futures import ThreadPoolExecutor
from unittest import TestCase
from unittest.mock import MagicMock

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
