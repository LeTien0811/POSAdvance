import django.db.models.deletion
import uuid
from django.db import migrations, models


class Migration(migrations.Migration):

    initial = True

    dependencies = [
    ]

    operations = [
        migrations.CreateModel(
            name='Conversation',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('owner_subject', models.CharField(db_index=True, max_length=256)),
                ('group_id', models.CharField(blank=True, max_length=128)),
                ('merchant_id', models.CharField(blank=True, db_index=True, max_length=128)),
                ('store_id', models.CharField(blank=True, max_length=128)),
                ('title', models.CharField(blank=True, max_length=256)),
                ('purpose', models.CharField(choices=[('CHAT', 'Chat'), ('TAX_QA', 'Tax Qa'), ('DOCUMENT', 'Document')], default='CHAT', max_length=16)),
                ('locale', models.CharField(default='vi-VN', max_length=16)),
                ('status', models.CharField(choices=[('ACTIVE', 'Active'), ('ARCHIVED', 'Archived'), ('DELETED', 'Deleted')], default='ACTIVE', max_length=16)),
                ('idempotency_key', models.CharField(blank=True, max_length=256)),
                ('payload_hash', models.CharField(blank=True, max_length=64)),
            ],
            options={
                'constraints': [models.UniqueConstraint(condition=models.Q(('idempotency_key__gt', '')), fields=('owner_subject', 'group_id', 'merchant_id', 'store_id', 'idempotency_key'), name='uniq_conversation_owner_idempotency')],
            },
        ),
        migrations.CreateModel(
            name='ConversationMessage',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('sequence_no', models.PositiveIntegerField()),
                ('role', models.CharField(choices=[('USER', 'User'), ('ASSISTANT', 'Assistant'), ('SYSTEM_INTERNAL', 'System Internal')], max_length=16)),
                ('body', models.TextField()),
                ('client_message_id', models.CharField(blank=True, max_length=256)),
                ('request_id', models.UUIDField(blank=True, db_index=True, null=True)),
                ('status', models.CharField(choices=[('SAVED', 'Saved'), ('PENDING', 'Pending'), ('FINAL', 'Final'), ('FAILED', 'Failed')], default='SAVED', max_length=16)),
                ('quality_flags', models.JSONField(default=list)),
                ('conversation', models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name='messages', to='conversation.conversation')),
            ],
            options={
                'ordering': ['conversation_id', 'sequence_no'],
            },
        ),
        migrations.CreateModel(
            name='ConversationParticipant',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('subject', models.CharField(max_length=256)),
                ('role', models.CharField(default='OWNER', max_length=32)),
                ('conversation', models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name='participants', to='conversation.conversation')),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='MessageCitation',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('citation_index', models.PositiveIntegerField()),
                ('legal_revision_id', models.UUIDField(blank=True, null=True)),
                ('legal_section_id', models.UUIDField(blank=True, null=True)),
                ('legal_chunk_id', models.UUIDField(blank=True, null=True)),
                ('citation_label', models.CharField(blank=True, max_length=256)),
                ('source_url', models.CharField(blank=True, max_length=1024)),
                ('message', models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name='citations', to='conversation.conversationmessage')),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.AddConstraint(
            model_name='conversationmessage',
            constraint=models.UniqueConstraint(fields=('conversation', 'sequence_no'), name='uniq_message_sequence'),
        ),
        migrations.AddConstraint(
            model_name='conversationmessage',
            constraint=models.UniqueConstraint(condition=models.Q(('client_message_id__gt', '')), fields=('conversation', 'client_message_id'), name='uniq_message_client_id'),
        ),
    ]
