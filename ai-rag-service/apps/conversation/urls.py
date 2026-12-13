"""Route conversation v1 + v1.1 GET/archive (DEC-18, BUG-007)."""
from django.urls import path

from .views import (ConversationArchiveView, ConversationDetailView,
                    ConversationListView, ConversationMessageView)

urlpatterns = [
    path("conversations", ConversationListView.as_view()),
    path("conversations/<uuid:conversation_id>",
         ConversationDetailView.as_view()),
    path("conversations/<uuid:conversation_id>/archive",
         ConversationArchiveView.as_view()),
    path("conversations/<uuid:conversation_id>/messages",
         ConversationMessageView.as_view()),
]
