from django.core.management.base import CommandError
from django.test import SimpleTestCase

from .management.commands.prepare_legal_embeddings import (
    _loopback_ollama, _require_qa_database, _validated_vector,
)
from .models import EMBEDDING_DIMENSIONS


class PrepareLegalEmbeddingsGuardTests(SimpleTestCase):
    def test_rejects_non_loopback_embedding_url_and_credentials(self):
        self.assertEqual(_loopback_ollama("http://127.0.0.1:11434/"), "http://127.0.0.1:11434")
        for url in ("https://remote.invalid", "http://user@localhost:11434",
                    "http://127.0.0.1:11434/proxy", "ftp://localhost"):
            with self.subTest(url=url), self.assertRaises(CommandError):
                _loopback_ollama(url)

    def test_database_must_be_explicit_postgres_qa_loopback(self):
        db = {"NAME": "posadvance_machine_qa", "HOST": "127.0.0.1"}
        _require_qa_database("postgresql", db, "posadvance_machine_qa")
        with self.assertRaises(CommandError):
            _require_qa_database("postgresql", db, "another_qa")
        with self.assertRaises(CommandError):
            _require_qa_database("sqlite", db, "posadvance_machine_qa")
        with self.assertRaises(CommandError):
            _require_qa_database("postgresql", {**db, "HOST": "db.internal"}, "posadvance_machine_qa")
        with self.assertRaises(CommandError):
            _require_qa_database("postgresql", {**db, "NAME": "production"}, "production")

    def test_rejects_wrong_dimension_non_finite_and_zero_vectors(self):
        vector = [0.0] * (EMBEDDING_DIMENSIONS - 1) + [0.2]
        self.assertEqual(_validated_vector({"embedding": vector}), vector)
        for invalid in ([0.2], [0.0] * EMBEDDING_DIMENSIONS, vector[:-1] + [float("nan")],
                        vector[:-1] + [True]):
            with self.assertRaises(CommandError):
                _validated_vector({"embedding": invalid})
