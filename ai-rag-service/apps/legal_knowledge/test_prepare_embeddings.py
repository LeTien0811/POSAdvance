from contextlib import nullcontext
from io import StringIO
from types import SimpleNamespace
from unittest.mock import Mock, patch
from uuid import UUID

from django.core.management import call_command
from django.core.management.base import CommandError
from django.test import SimpleTestCase, override_settings

from .management.commands import prepare_legal_embeddings as command
from .management.commands.prepare_legal_embeddings import (
    _loopback_ollama, _require_qa_database, _validated_vector,
)
from .models import EMBEDDING_DIMENSIONS, LegalDocumentRevision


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


class PrepareLegalEmbeddingsEvidenceTests(SimpleTestCase):
    def setUp(self):
        self.state = LegalDocumentRevision.ReviewStatus
        self.revision_id = UUID(int=1)
        self.chunk_id = UUID(int=2)
        self.revision = SimpleNamespace(id=self.revision_id, review_status=self.state.APPROVED)
        self.digest = "a" * 64
        self.text_hash = "c" * 64

    def test_only_saved_current_approval_seal_is_eligible(self):
        with (patch.object(command, "approved_review_digest", return_value=self.digest) as saved,
              patch.object(command, "revision_chunk_digest", return_value=self.digest) as current):
            for state in (self.state.PENDING_REVIEW, self.state.DRAFT, self.state.RETRACTED):
                self.revision.review_status = state
                self.assertIsNone(command._matching_digest(self.revision))
            saved.assert_not_called()
            current.assert_not_called()
            for state in (self.state.APPROVED, self.state.PUBLISHED):
                self.revision.review_status = state
                self.assertEqual(command._matching_digest(self.revision), self.digest)
            saved.return_value = None  # Old reviews without evidence fail closed.
            self.assertIsNone(command._matching_digest(self.revision))
            saved.return_value = self.digest
            current.return_value = "b" * 64
            self.assertIsNone(command._matching_digest(self.revision))

    def test_candidate_selection_skips_unsealed_revisions_and_keeps_snapshot(self):
        chunks = Mock()
        chunks.values_list.return_value = [(self.chunk_id, self.text_hash, "đã duyệt")]
        with (patch.object(command, "_candidate_revisions", return_value=[object(), self.revision, object()]),
              patch.object(command, "_approved_chunks", side_effect=[None, (self.digest, chunks)]) as inspect):
            self.assertEqual(command._select_candidates(1), [
                command._ApprovedChunk(self.chunk_id, self.revision_id, self.digest, self.text_hash, "đã duyệt"),
            ])
        self.assertEqual(inspect.call_count, 2)

    def test_materialized_candidate_rechecked_under_revision_lock_before_update(self):
        row = command._ApprovedChunk(self.chunk_id, self.revision_id, self.digest, self.text_hash, "đã duyệt")
        batch = [(row, [0.1])]
        with (patch.object(command.transaction, "atomic", side_effect=nullcontext) as atomic,
              patch.object(command.LegalDocumentRevision.objects, "select_for_update") as lock,
              patch.object(command, "_matching_digest", return_value="b" * 64) as matching,
              patch.object(command, "_eligible") as eligible):
            locked_rows = lock.return_value.filter.return_value
            locked_rows.first.return_value = self.revision
            self.assertEqual(command._write_batch(batch, "bge-m3"), 0)
            eligible.assert_not_called()
            locked_rows.first.return_value = None  # state/scope changed during embed.
            matching.return_value = self.digest
            self.assertEqual(command._write_batch(batch, "bge-m3"), 0)
            eligible.assert_not_called()
            locked_rows.first.return_value = self.revision
            filtered = eligible.return_value.filter.return_value
            filtered.update.return_value = 0  # vector or release added during embed.
            self.assertEqual(command._write_batch(batch, "bge-m3"), 0)
            filtered.update.return_value = 1
            self.assertEqual(command._write_batch(batch, "bge-m3"), 1)
            self.assertEqual(atomic.call_count, 4)
            lock.assert_called_with(of=("self",))
            lock.return_value.filter.assert_called_with(
                id=self.revision_id, review_status__in=(self.state.APPROVED, self.state.PUBLISHED),
                document__merchant_id="",
            )
            eligible.return_value.filter.assert_called_with(
                id=self.chunk_id, revision_id=self.revision_id,
                text_hash=self.text_hash, verbatim_text="đã duyệt",
            )
            filtered.update.assert_called_with(dense_embedding=[0.1], embedding_model="bge-m3")

    def test_eligible_query_excludes_current_and_legacy_release_members(self):
        with patch.object(command.LegalChunk.objects, "filter") as query:
            command._eligible()
        query.assert_called_once_with(
            revision__review_status__in=(self.state.APPROVED, self.state.PUBLISHED),
            revision__document__merchant_id="",
            dense_embedding__isnull=True, index_memberships__isnull=True,
            index_release_id__isnull=True,
        )

    def test_preview_counts_only_reviewed_candidates_without_opening_ollama(self):
        chunks = Mock()
        chunks.count.return_value = 3
        stdout = StringIO()
        with (patch.object(command, "_require_qa_database"),
              patch.object(command, "_candidate_revisions", return_value=[object(), self.revision]),
              patch.object(command, "_approved_chunks", side_effect=[None, (self.digest, chunks)]),
              patch.object(command, "build_opener") as opener,
              patch.object(command, "_write_batch") as write):
            call_command(command.Command(), qa_database="legal_qa", limit=1, stdout=stdout)
        self.assertIn("3 chunk APPROVED/PUBLISHED", stdout.getvalue())
        opener.assert_not_called()
        write.assert_not_called()

    @override_settings(EMBEDDING_PROVIDER="ollama", EMBEDDING_MODEL="bge-m3",
                       EMBEDDING_DIMENSIONS=EMBEDDING_DIMENSIONS, OLLAMA_BASE_URL="http://127.0.0.1:11434")
    def test_apply_only_embeds_selected_approved_snapshot(self):
        row = command._ApprovedChunk(self.chunk_id, self.revision_id, self.digest, self.text_hash, "đã duyệt")
        stdout = StringIO()
        with (patch.object(command, "_require_qa_database"),
              patch.object(command, "_select_candidates", return_value=[row]),
              patch.object(command, "build_opener") as opener,
              patch.object(command, "_embed", return_value=[0.1]) as embed,
              patch.object(command, "_write_batch", return_value=1) as write):
            call_command(command.Command(), qa_database="legal_qa", limit=1, apply=True, stdout=stdout)
        embed.assert_called_once_with("http://127.0.0.1:11434", "bge-m3", "đã duyệt", opener.return_value)
        write.assert_called_once_with([(row, [0.1])], "bge-m3")
        self.assertIn("1/1 chunk", stdout.getvalue())
