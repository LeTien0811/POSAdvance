import django.db.models.deletion
import uuid
from django.db import migrations, models


class Migration(migrations.Migration):

    initial = True

    dependencies = [
    ]

    operations = [
        migrations.CreateModel(
            name='EventOutbox',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('event_type', models.CharField(db_index=True, max_length=128)),
                ('topic', models.CharField(max_length=256)),
                ('aggregate_id', models.CharField(db_index=True, max_length=256)),
                ('aggregate_version', models.PositiveIntegerField(default=1)),
                ('schema_version', models.PositiveIntegerField(default=1)),
                ('payload', models.JSONField(default=dict)),
                ('status', models.CharField(choices=[('PENDING', 'Pending'), ('SENT', 'Sent'), ('RETRY_SCHEDULED', 'Retry Scheduled'), ('QUARANTINED', 'Quarantined'), ('DEAD_LETTER', 'Dead Letter')], db_index=True, default='PENDING', max_length=32)),
                ('attempt_no', models.PositiveIntegerField(default=0)),
                ('max_attempts', models.PositiveIntegerField(default=8)),
                ('last_error_code', models.CharField(blank=True, max_length=128)),
                ('claimed_by', models.CharField(blank=True, max_length=256)),
                ('next_retry_at', models.DateTimeField(blank=True, null=True)),
                ('sent_at', models.DateTimeField(blank=True, null=True)),
                ('lease_expires_at', models.DateTimeField(blank=True, null=True)),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='AiRequest',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('conversation_id', models.UUIDField(blank=True, db_index=True, null=True)),
                ('owner_subject', models.CharField(db_index=True, max_length=256)),
                ('group_id', models.CharField(blank=True, max_length=128)),
                ('merchant_id', models.CharField(blank=True, db_index=True, max_length=128)),
                ('store_id', models.CharField(blank=True, max_length=128)),
                ('request_type', models.CharField(choices=[('CHAT', 'Chat'), ('TAX_RAG', 'Tax Rag'), ('DOCUMENT', 'Document'), ('ANALYSIS', 'Analysis')], max_length=16)),
                ('prompt', models.TextField()),
                ('effective_at', models.DateField(blank=True, null=True)),
                ('context', models.JSONField(default=dict)),
                ('status', models.CharField(choices=[('ACCEPTED', 'Accepted'), ('ROUTED', 'Routed'), ('CPU_RUNNING', 'Cpu Running'), ('GPU_READY', 'Gpu Ready'), ('GPU_RUNNING', 'Gpu Running'), ('VERIFYING', 'Verifying'), ('COMPLETED', 'Completed'), ('NEEDS_REVIEW', 'Needs Review'), ('FAILED', 'Failed'), ('CANCEL_REQUESTED', 'Cancel Requested'), ('CANCELLED', 'Cancelled'), ('TIMED_OUT', 'Timed Out')], db_index=True, default='ACCEPTED', max_length=32)),
                ('idempotency_key', models.CharField(blank=True, max_length=256)),
                ('payload_hash', models.CharField(blank=True, max_length=64)),
                ('rule_bundle_id', models.UUIDField(blank=True, null=True)),
                ('rule_bundle_version', models.PositiveIntegerField(blank=True, null=True)),
                ('index_release_id', models.UUIDField(blank=True, null=True)),
                ('result_message_id', models.UUIDField(blank=True, null=True)),
                ('error_code', models.CharField(blank=True, max_length=128)),
                ('claimed_by_worker', models.CharField(blank=True, db_index=True, max_length=256)),
                ('lease_expires_at', models.DateTimeField(blank=True, null=True)),
                ('fencing_token', models.PositiveBigIntegerField(default=0)),
                ('heartbeat_at', models.DateTimeField(blank=True, null=True)),
                ('result_hash', models.CharField(blank=True, max_length=64)),
                ('published_at', models.DateTimeField(blank=True, null=True)),
                ('version', models.PositiveIntegerField(default=1)),
                ('deadline_at', models.DateTimeField(blank=True, null=True)),
            ],
            options={
                'constraints': [models.UniqueConstraint(condition=models.Q(('idempotency_key__gt', '')), fields=('owner_subject', 'group_id', 'merchant_id', 'store_id', 'idempotency_key'), name='uniq_ai_request_idempotency')],
            },
        ),
        migrations.CreateModel(
            name='AiDeliveryEvent',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('status', models.CharField(max_length=32)),
                ('result_ref', models.CharField(blank=True, max_length=256)),
                ('version', models.PositiveIntegerField()),
                ('request', models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name='delivery_events', to='ai_orchestration.airequest')),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='BusinessFactSnapshot',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('merchant_id', models.CharField(blank=True, db_index=True, max_length=128)),
                ('as_of', models.DateField(blank=True, null=True)),
                ('facts', models.JSONField(default=list)),
                ('fetched_by_subject', models.CharField(blank=True, max_length=256)),
                ('request', models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name='business_fact_snapshots', to='ai_orchestration.airequest')),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='EventInbox',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('event_id', models.CharField(max_length=256)),
                ('consumer_group', models.CharField(max_length=128)),
                ('topic', models.CharField(blank=True, max_length=256)),
                ('schema_version', models.PositiveIntegerField(default=1)),
                ('payload_hash', models.CharField(blank=True, max_length=64)),
                ('processed_at', models.DateTimeField(auto_now_add=True)),
            ],
            options={
                'constraints': [models.UniqueConstraint(fields=('event_id', 'consumer_group'), name='uniq_event_inbox')],
            },
        ),
        migrations.CreateModel(
            name='EvidenceSnapshot',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('index_release_id', models.UUIDField(blank=True, null=True)),
                ('corpus_hash', models.CharField(blank=True, max_length=64)),
                ('rule_bundle_version', models.PositiveIntegerField(blank=True, null=True)),
                ('merchant_id', models.CharField(blank=True, max_length=128)),
                ('items', models.JSONField(default=list)),
                ('request', models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name='evidence_snapshots', to='ai_orchestration.airequest')),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='AiAnswerValidation',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('generation_ref', models.CharField(blank=True, max_length=256)),
                ('validation_status', models.CharField(choices=[('PASS', 'Pass'), ('FAIL', 'Fail'), ('INSUFFICIENT_EVIDENCE', 'Insufficient Evidence'), ('NEEDS_REVIEW', 'Needs Review')], max_length=32)),
                ('citation_count', models.PositiveIntegerField(default=0)),
                ('quality_flags', models.JSONField(default=list)),
                ('validated_at', models.DateTimeField(auto_now_add=True)),
                ('request', models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name='validations', to='ai_orchestration.airequest')),
                ('evidence_snapshot', models.ForeignKey(blank=True, null=True, on_delete=django.db.models.deletion.PROTECT, related_name='validations', to='ai_orchestration.evidencesnapshot')),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='AiRequestStage',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('stage', models.CharField(choices=[('ROUTE', 'Route'), ('EMBED', 'Embed'), ('RETRIEVE', 'Retrieve'), ('RERANK', 'Rerank'), ('GENERATE', 'Generate'), ('VERIFY', 'Verify')], max_length=16)),
                ('status', models.CharField(choices=[('PENDING', 'Pending'), ('RUNNING', 'Running'), ('SUCCEEDED', 'Succeeded'), ('FAILED', 'Failed'), ('SKIPPED', 'Skipped')], default='PENDING', max_length=16)),
                ('attempt_no', models.PositiveIntegerField(default=0)),
                ('checkpoint', models.JSONField(default=dict)),
                ('error_code', models.CharField(blank=True, max_length=128)),
                ('started_at', models.DateTimeField(blank=True, null=True)),
                ('finished_at', models.DateTimeField(blank=True, null=True)),
                ('request', models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name='stages', to='ai_orchestration.airequest')),
            ],
            options={
                'constraints': [models.UniqueConstraint(fields=('request', 'stage'), name='uniq_ai_request_stage')],
            },
        ),
    ]
