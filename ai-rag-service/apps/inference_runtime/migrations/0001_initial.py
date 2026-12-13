import django.db.models.deletion
import uuid
from django.db import migrations, models


class Migration(migrations.Migration):

    initial = True

    dependencies = [
    ]

    operations = [
        migrations.CreateModel(
            name='GpuDevice',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('device_key', models.CharField(max_length=128, unique=True)),
                ('total_vram_mb', models.PositiveIntegerField()),
                ('reserved_vram_mb', models.PositiveIntegerField(default=0)),
                ('status', models.CharField(default='READY', max_length=16)),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='GpuQuota',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('merchant_id', models.CharField(max_length=128, unique=True)),
                ('max_queued_jobs', models.PositiveIntegerField(default=5)),
                ('max_active_generations', models.PositiveIntegerField(default=1)),
                ('max_tokens_per_request', models.PositiveIntegerField(default=2048)),
                ('version', models.PositiveIntegerField(default=1)),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='RuntimeProfile',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('name', models.CharField(max_length=128, unique=True)),
                ('backend', models.CharField(default='LLAMA_CPP', max_length=32)),
                ('context_length', models.PositiveIntegerField(default=4096)),
                ('gpu_layers', models.IntegerField(default=-1)),
                ('cpu_threads', models.PositiveIntegerField(default=4)),
                ('sampling', models.JSONField(default=dict)),
                ('max_concurrent_generations', models.PositiveIntegerField(default=1)),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='WorkerNode',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('worker_subject', models.CharField(max_length=256, unique=True)),
                ('client_id', models.CharField(blank=True, max_length=128)),
                ('kind', models.CharField(choices=[('CPU', 'Cpu'), ('GPU', 'Gpu'), ('BOTH', 'Both')], default='BOTH', max_length=8)),
                ('worker_health', models.CharField(default='UNKNOWN', max_length=16)),
                ('model_readiness', models.CharField(default='UNKNOWN', max_length=16)),
                ('model_revision', models.CharField(blank=True, max_length=256)),
                ('supported_tasks', models.JSONField(default=list)),
                ('capacity_total', models.PositiveIntegerField(default=0)),
                ('capacity_in_use', models.PositiveIntegerField(default=0)),
                ('desired_state', models.CharField(default='RUNNING', max_length=16)),
                ('desired_reason', models.CharField(blank=True, max_length=256)),
                ('desired_by_subject', models.CharField(blank=True, max_length=256)),
                ('desired_at', models.DateTimeField(blank=True, null=True)),
                ('last_heartbeat_at', models.DateTimeField(blank=True, null=True)),
                ('heartbeat_seq', models.BigIntegerField(default=0)),
                ('degraded_reason', models.CharField(blank=True, max_length=256)),
                ('cpu_percent', models.FloatField(blank=True, null=True)),
                ('gpu_percent', models.FloatField(blank=True, null=True)),
                ('vram_used_mb', models.PositiveIntegerField(blank=True, null=True)),
                ('vram_total_mb', models.PositiveIntegerField(blank=True, null=True)),
                ('version', models.PositiveIntegerField(default=1)),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='GpuLease',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('job_id', models.UUIDField(db_index=True)),
                ('request_id', models.UUIDField(blank=True, db_index=True, null=True)),
                ('merchant_id', models.CharField(blank=True, db_index=True, max_length=128)),
                ('worker_subject', models.CharField(blank=True, db_index=True, max_length=256)),
                ('fencing_epoch', models.PositiveBigIntegerField(default=1)),
                ('renewed_at', models.DateTimeField(blank=True, null=True)),
                ('generation_token', models.CharField(max_length=64)),
                ('status', models.CharField(choices=[('ACTIVE', 'Active'), ('RELEASED', 'Released'), ('EXPIRED', 'Expired')], db_index=True, default='ACTIVE', max_length=16)),
                ('expires_at', models.DateTimeField()),
                ('gpu_device', models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, related_name='leases', to='inference_runtime.gpudevice')),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='ModelInstance',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('artifact_id', models.UUIDField(db_index=True)),
                ('state', models.CharField(db_index=True, default='LOADING', max_length=16)),
                ('peak_vram_mb', models.PositiveIntegerField(default=0)),
                ('model_revision', models.CharField(blank=True, max_length=256)),
                ('supported_tasks', models.JSONField(default=list)),
                ('last_heartbeat_at', models.DateTimeField(blank=True, null=True)),
                ('gpu_device', models.ForeignKey(blank=True, null=True, on_delete=django.db.models.deletion.PROTECT, related_name='instances', to='inference_runtime.gpudevice')),
                ('profile', models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, related_name='instances', to='inference_runtime.runtimeprofile')),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='InferenceExecution',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('request_id', models.UUIDField(db_index=True)),
                ('artifact_id', models.UUIDField()),
                ('status', models.CharField(default='RUNNING', max_length=16)),
                ('prompt_tokens', models.PositiveIntegerField(default=0)),
                ('generated_tokens', models.PositiveIntegerField(default=0)),
                ('ttft_ms', models.PositiveIntegerField(blank=True, null=True)),
                ('latency_ms', models.PositiveIntegerField(blank=True, null=True)),
                ('peak_vram_mb', models.PositiveIntegerField(default=0)),
                ('error_code', models.CharField(blank=True, max_length=128)),
                ('profile', models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, related_name='executions', to='inference_runtime.runtimeprofile')),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='AvailabilityHistory',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('status', models.CharField(db_index=True, max_length=16)),
                ('reason', models.CharField(blank=True, max_length=128)),
                ('observed_at', models.DateTimeField(db_index=True)),
                ('worker', models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name='availability_history', to='inference_runtime.workernode')),
            ],
            options={
                'abstract': False,
            },
        ),
    ]
