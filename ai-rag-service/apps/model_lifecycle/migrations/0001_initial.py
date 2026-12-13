import django.db.models.deletion
import uuid
from django.db import migrations, models


class Migration(migrations.Migration):

    initial = True

    dependencies = [
    ]

    operations = [
        migrations.CreateModel(
            name='BenchmarkDataset',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('name', models.CharField(max_length=256)),
                ('version', models.CharField(max_length=64)),
                ('split', models.CharField(default='HOLDOUT', max_length=16)),
                ('dataset_hash', models.CharField(max_length=64)),
                ('sample_count', models.PositiveIntegerField(default=0)),
                ('approved', models.BooleanField(default=False)),
                ('contains_tenant_records', models.BooleanField(default=False)),
                ('training_policy_ref', models.CharField(blank=True, max_length=512)),
                ('provenance_ref', models.CharField(blank=True, max_length=512)),
            ],
            options={
                'constraints': [models.UniqueConstraint(fields=('name', 'version', 'split'), name='uniq_benchmark_dataset')],
            },
        ),
        migrations.CreateModel(
            name='EvaluationRun',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('run_type', models.CharField(choices=[('MODEL_ONLY', 'Model Only'), ('FIXED_CONTEXT_RAG', 'Fixed Context Rag'), ('E2E_RAG', 'E2E Rag'), ('HARDWARE_QUANT', 'Hardware Quant')], max_length=32)),
                ('corpus_version_id', models.UUIDField(blank=True, null=True)),
                ('runtime_profile_id', models.UUIDField(blank=True, null=True)),
                ('rule_bundle_version', models.PositiveIntegerField(blank=True, null=True)),
                ('manifest', models.JSONField(default=dict)),
                ('aggregate_metrics', models.JSONField(default=dict)),
                ('status', models.CharField(choices=[('QUEUED', 'Queued'), ('RUNNING', 'Running'), ('SUCCEEDED', 'Succeeded'), ('FAILED', 'Failed')], default='QUEUED', max_length=16)),
                ('job_id', models.UUIDField(blank=True, null=True)),
                ('created_by_subject', models.CharField(max_length=256)),
                ('dataset', models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, related_name='evaluation_runs', to='model_lifecycle.benchmarkdataset')),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='EvaluationSampleResult',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('sample_key', models.CharField(max_length=256)),
                ('scores', models.JSONField(default=dict)),
                ('severity', models.CharField(default='NONE', max_length=16)),
                ('failure_note', models.TextField(blank=True)),
                ('evaluation_run', models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name='sample_results', to='model_lifecycle.evaluationrun')),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='ModelArtifact',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('family', models.CharField(choices=[('QWEN3', 'Qwen3'), ('GEMMA3', 'Gemma3'), ('BGE_M3', 'Bge M3'), ('BGE_RERANKER', 'Bge Reranker'), ('GPT_OSS', 'Gpt Oss'), ('OTHER', 'Other')], db_index=True, max_length=32)),
                ('source_repo', models.CharField(max_length=512)),
                ('source_revision', models.CharField(max_length=256)),
                ('artifact_format', models.CharField(default='GGUF', max_length=32)),
                ('quantization', models.CharField(blank=True, max_length=32)),
                ('storage_ref', models.CharField(blank=True, max_length=1024)),
                ('sha256', models.CharField(db_index=True, max_length=64)),
                ('license_name', models.CharField(blank=True, max_length=128)),
                ('license_accepted', models.BooleanField(default=False)),
                ('lifecycle_status', models.CharField(choices=[('IMPORTED', 'Imported'), ('BASELINE_EVALUATED', 'Baseline Evaluated'), ('QUANTIZED', 'Quantized'), ('QUANT_EVALUATED', 'Quant Evaluated'), ('APPROVED', 'Approved'), ('DEPLOYED', 'Deployed'), ('REJECTED', 'Rejected'), ('RETIRED', 'Retired')], db_index=True, default='IMPORTED', max_length=32)),
                ('imported_by_subject', models.CharField(max_length=256)),
                ('parent_artifact', models.ForeignKey(blank=True, null=True, on_delete=django.db.models.deletion.PROTECT, related_name='children', to='model_lifecycle.modelartifact')),
            ],
        ),
        migrations.CreateModel(
            name='FineTuneRun',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('method', models.CharField(default='LORA', max_length=16)),
                ('config', models.JSONField(default=dict)),
                ('resource_profile', models.CharField(default='TRAIN_CPU_OFFLOAD', max_length=64)),
                ('status', models.CharField(choices=[('QUEUED', 'Queued'), ('RUNNING', 'Running'), ('SUCCEEDED', 'Succeeded'), ('FAILED', 'Failed'), ('CANCELLED', 'Cancelled')], default='QUEUED', max_length=16)),
                ('job_id', models.UUIDField(blank=True, null=True)),
                ('created_by_subject', models.CharField(max_length=256)),
                ('train_dataset', models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, related_name='fine_tune_runs', to='model_lifecycle.benchmarkdataset')),
                ('adapter_artifact', models.ForeignKey(blank=True, null=True, on_delete=django.db.models.deletion.PROTECT, related_name='produced_by_fine_tune', to='model_lifecycle.modelartifact')),
                ('base_artifact', models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, related_name='fine_tune_runs', to='model_lifecycle.modelartifact')),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.AddField(
            model_name='evaluationrun',
            name='baseline_artifact',
            field=models.ForeignKey(blank=True, null=True, on_delete=django.db.models.deletion.PROTECT, related_name='baseline_evaluation_runs', to='model_lifecycle.modelartifact'),
        ),
        migrations.AddField(
            model_name='evaluationrun',
            name='candidate_artifact',
            field=models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, related_name='evaluation_runs', to='model_lifecycle.modelartifact'),
        ),
        migrations.CreateModel(
            name='ModelComparison',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('quality_policy_version', models.CharField(default='v1', max_length=32)),
                ('status', models.CharField(choices=[('QUEUED', 'Queued'), ('RUNNING', 'Running'), ('COMPLETED', 'Completed'), ('APPROVED', 'Approved'), ('REJECTED', 'Rejected'), ('FAILED', 'Failed')], db_index=True, default='QUEUED', max_length=32)),
                ('scorecard', models.JSONField(default=dict)),
                ('created_by_subject', models.CharField(max_length=256)),
                ('baseline_artifact', models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, related_name='baseline_comparisons', to='model_lifecycle.modelartifact')),
                ('candidate_artifact', models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, related_name='comparisons', to='model_lifecycle.modelartifact')),
                ('dataset', models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, related_name='comparisons', to='model_lifecycle.benchmarkdataset')),
                ('evaluation_run', models.ForeignKey(blank=True, null=True, on_delete=django.db.models.deletion.PROTECT, related_name='comparisons', to='model_lifecycle.evaluationrun')),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='ModelRelease',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('environment', models.CharField(default='PILOT', max_length=64)),
                ('capability', models.CharField(default='TAX_QA', max_length=64)),
                ('status', models.CharField(choices=[('CANARY', 'Canary'), ('ACTIVE', 'Active'), ('SUPERSEDED', 'Superseded'), ('ROLLED_BACK', 'Rolled Back'), ('RETIRED', 'Retired')], db_index=True, default='CANARY', max_length=16)),
                ('canary_percent', models.PositiveSmallIntegerField(default=0)),
                ('activated_by_subject', models.CharField(blank=True, max_length=256)),
                ('activation_reason', models.TextField(blank=True)),
                ('artifact', models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, related_name='releases', to='model_lifecycle.modelartifact')),
                ('previous_release', models.ForeignKey(blank=True, null=True, on_delete=django.db.models.deletion.PROTECT, related_name='successor_releases', to='model_lifecycle.modelrelease')),
                ('rollback_artifact', models.ForeignKey(blank=True, null=True, on_delete=django.db.models.deletion.PROTECT, related_name='rollback_releases', to='model_lifecycle.modelartifact')),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='ModelReview',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('reviewer_subject', models.CharField(max_length=256)),
                ('decision', models.CharField(max_length=16)),
                ('reason', models.TextField(blank=True)),
                ('hard_gates_passed', models.BooleanField(default=False)),
                ('comparison', models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, related_name='reviews', to='model_lifecycle.modelcomparison')),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='QuantizationRun',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('target_format', models.CharField(default='GGUF', max_length=32)),
                ('quantization_method', models.CharField(max_length=32)),
                ('toolchain_revision', models.CharField(max_length=256)),
                ('status', models.CharField(choices=[('QUEUED', 'Queued'), ('RUNNING', 'Running'), ('SUCCEEDED', 'Succeeded'), ('FAILED', 'Failed')], default='QUEUED', max_length=16)),
                ('job_id', models.UUIDField(blank=True, null=True)),
                ('created_by_subject', models.CharField(max_length=256)),
                ('calibration_dataset', models.ForeignKey(blank=True, null=True, on_delete=django.db.models.deletion.PROTECT, related_name='quantization_runs', to='model_lifecycle.benchmarkdataset')),
                ('input_artifact', models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, related_name='quantization_runs', to='model_lifecycle.modelartifact')),
                ('output_artifact', models.ForeignKey(blank=True, null=True, on_delete=django.db.models.deletion.PROTECT, related_name='produced_by_quantization', to='model_lifecycle.modelartifact')),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.AddConstraint(
            model_name='modelartifact',
            constraint=models.UniqueConstraint(fields=('source_repo', 'source_revision', 'sha256'), name='uniq_model_artifact_source'),
        ),
    ]
