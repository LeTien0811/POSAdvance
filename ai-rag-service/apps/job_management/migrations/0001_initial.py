import django.db.models.deletion
import uuid
from django.db import migrations, models


class Migration(migrations.Migration):

    initial = True

    dependencies = [
    ]

    operations = [
        migrations.CreateModel(
            name='WorkerJob',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('job_type', models.CharField(choices=[('AI_CPU', 'Ai Cpu'), ('AI_GPU', 'Ai Gpu'), ('EMBED', 'Embed'), ('INDEX', 'Index'), ('QUANT', 'Quant'), ('EVAL', 'Eval'), ('TRAIN', 'Train'), ('CLEANUP', 'Cleanup'), ('DOCUMENT', 'Document')], db_index=True, max_length=32)),
                ('owner_module', models.CharField(db_index=True, max_length=64)),
                ('resource_id', models.CharField(db_index=True, max_length=256)),
                ('group_id', models.CharField(blank=True, max_length=128)),
                ('merchant_id', models.CharField(blank=True, db_index=True, max_length=128)),
                ('status', models.CharField(choices=[('QUEUED', 'Queued'), ('RUNNING', 'Running'), ('RETRY_SCHEDULED', 'Retry Scheduled'), ('SUCCEEDED', 'Succeeded'), ('FAILED', 'Failed'), ('CANCEL_REQUESTED', 'Cancel Requested'), ('CANCELLED', 'Cancelled'), ('DEAD_LETTER', 'Dead Letter')], db_index=True, default='QUEUED', max_length=32)),
                ('priority', models.IntegerField(default=0)),
                ('attempt_no', models.PositiveIntegerField(default=0)),
                ('max_attempts', models.PositiveIntegerField(default=3)),
                ('progress_percent', models.PositiveIntegerField(default=0)),
                ('idempotency_key', models.CharField(blank=True, max_length=256)),
                ('correlation_id', models.CharField(blank=True, db_index=True, max_length=64)),
                ('error_code', models.CharField(blank=True, max_length=128)),
                ('requested_by_subject', models.CharField(blank=True, max_length=256)),
                ('leased_by_worker', models.CharField(blank=True, db_index=True, max_length=256)),
                ('lease_expires_at', models.DateTimeField(blank=True, null=True)),
                ('fencing_token', models.PositiveBigIntegerField(default=0)),
                ('heartbeat_at', models.DateTimeField(blank=True, null=True)),
                ('result_ref', models.CharField(blank=True, max_length=512)),
                ('result_hash', models.CharField(blank=True, max_length=64)),
                ('version', models.PositiveIntegerField(default=1)),
            ],
            options={
                'constraints': [models.UniqueConstraint(condition=models.Q(('idempotency_key__gt', '')), fields=('owner_module', 'idempotency_key'), name='uniq_job_owner_idempotency')],
            },
        ),
        migrations.CreateModel(
            name='JobRetrySchedule',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('retry_at', models.DateTimeField(db_index=True)),
                ('reason', models.CharField(blank=True, max_length=256)),
                ('dispatched_at', models.DateTimeField(blank=True, null=True)),
                ('job', models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name='retry_schedules', to='job_management.workerjob')),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='JobDependency',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('depends_on', models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name='dependents', to='job_management.workerjob')),
                ('job', models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name='dependencies', to='job_management.workerjob')),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='JobDeadLetter',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('event_id', models.CharField(blank=True, db_index=True, max_length=256)),
                ('topic', models.CharField(blank=True, max_length=256)),
                ('error_code', models.CharField(max_length=128)),
                ('payload_ref', models.CharField(blank=True, max_length=512)),
                ('replayed_at', models.DateTimeField(blank=True, null=True)),
                ('replayed_by_subject', models.CharField(blank=True, max_length=256)),
                ('job', models.ForeignKey(blank=True, null=True, on_delete=django.db.models.deletion.CASCADE, related_name='dead_letters', to='job_management.workerjob')),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='JobCheckpoint',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('stage', models.CharField(max_length=64)),
                ('fencing_token', models.PositiveBigIntegerField(default=0)),
                ('checkpoint', models.JSONField(default=dict)),
                ('version', models.PositiveIntegerField(default=1)),
                ('job', models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name='checkpoints', to='job_management.workerjob')),
            ],
            options={
                'constraints': [models.UniqueConstraint(fields=('job', 'stage'), name='uniq_job_checkpoint_stage')],
            },
        ),
        migrations.CreateModel(
            name='JobAttempt',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('attempt_no', models.PositiveIntegerField()),
                ('status', models.CharField(max_length=32)),
                ('worker_id', models.CharField(blank=True, max_length=128)),
                ('fencing_token', models.PositiveBigIntegerField(default=0)),
                ('error_code', models.CharField(blank=True, max_length=128)),
                ('retryable', models.BooleanField(default=False)),
                ('checkpoint_ref', models.CharField(blank=True, max_length=512)),
                ('next_retry_at', models.DateTimeField(blank=True, null=True)),
                ('started_at', models.DateTimeField(blank=True, null=True)),
                ('finished_at', models.DateTimeField(blank=True, null=True)),
                ('job', models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name='attempts', to='job_management.workerjob')),
            ],
            options={
                'constraints': [models.UniqueConstraint(fields=('job', 'attempt_no'), name='uniq_job_attempt_no')],
            },
        ),
    ]
