"""Test nguồn model_lifecycle (NOT RUN): activate gate thiếu benchmark deny."""
from types import SimpleNamespace

from django.test import SimpleTestCase

from apps.model_lifecycle.services import (activation_gate_missing,
                                           build_scorecard)


def make_artifact():
    return SimpleNamespace(family="QWEN3", license_accepted=True,
                           license_name="Apache-2.0", sha256="a" * 64,
                           storage_ref="models/qwen3", lifecycle_status="APPROVED")


def make_evaluation(hardware="RTX_4050_6GB", complete=True):
    metrics = {}
    if complete:
        metrics = {"accuracy": 0.8, "citationPrecision": 0.9,
                   "refusalCorrectness": 0.9, "vietnameseQuality": 0.8,
                   "peakVramMb": 5000, "tokensPerSecond": 20,
                   "p95LatencyMs": 900, "loadTimeMs": 3000}
    return SimpleNamespace(status="SUCCEEDED", aggregate_metrics=metrics,
                           manifest={"hardwareProfile": hardware})


class ActivationGateTests(SimpleTestCase):
    def test_activate_gate_denies_without_benchmark(self):
        missing = activation_gate_missing(make_artifact(), [], [])
        self.assertIn("benchmarkScorecard", missing)
        self.assertIn("approvedComparison", missing)

    def test_activate_gate_denies_wrong_hardware_for_llm(self):
        # Benchmark không trên RTX 4050 6GB thì chưa đủ cho Qwen/Gemma.
        comparison = SimpleNamespace(status="APPROVED")
        missing = activation_gate_missing(
            make_artifact(), [make_evaluation(hardware="RTX_4090")],
            [comparison])
        self.assertIn("benchmarkScorecard", missing)

    def test_scorecard_missing_metrics_are_none_not_zero(self):
        card = build_scorecard(make_evaluation(complete=False))
        self.assertFalse(card["complete"])
        self.assertIsNone(card["quality"]["accuracy"])
        self.assertNotIn("winner", card)
