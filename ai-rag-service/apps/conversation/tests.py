"""Test nguồn conversation (NOT RUN): archive + list scope."""
from types import SimpleNamespace

from django.test import SimpleTestCase

from apps.common.authorization import VerifiedContext
from apps.conversation.models import Conversation
from apps.conversation.services import (apply_archive, conversation_scope_filters,
                                        conversation_visible)


def make_context(merchant="m1"):
    return VerifiedContext(subject="u1", group_id="g1", merchant_id=merchant,
                           permissions=frozenset({"machine.conversation.read"}))


class ConversationTests(SimpleTestCase):
    def test_archive_is_idempotent_and_keeps_history_readable(self):
        conversation = SimpleNamespace(status=Conversation.Status.ACTIVE)
        self.assertTrue(apply_archive(conversation))
        self.assertEqual(conversation.status, Conversation.Status.ARCHIVED)
        self.assertFalse(apply_archive(conversation))

    def test_get_list_scope_denies_other_tenant(self):
        other = SimpleNamespace(status="ACTIVE", purpose=Conversation.Purpose.CHAT, owner_subject="u1",
                                group_id="g1", merchant_id="m2", store_id="s2")
        self.assertFalse(conversation_visible(make_context(), other))
        self.assertEqual(
            conversation_scope_filters(make_context())["merchant_id__in"],
            ["", "m1"])

    def test_chat_store_history_is_exact_scope(self):
        conversation = SimpleNamespace(status="ACTIVE", purpose=Conversation.Purpose.CHAT,
                                       owner_subject="u1", group_id="g1", merchant_id="m1", store_id="s2")
        self.assertFalse(conversation_visible(make_context(), conversation))
        self.assertTrue(conversation_visible(VerifiedContext(subject="u1", group_id="g1",
                            merchant_id="m1", store_id="s2"), conversation))
