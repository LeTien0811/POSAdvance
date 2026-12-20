import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Route } from '@angular/router';
import { describeMachineProblem } from '@pos-advance/shared';
import { DialogModule } from 'primeng/dialog';
import { environment } from '../../../core/environment';
import { SystemFieldDefinition, SystemLoaderName, SystemSectionData, SystemSectionPageComponent } from '../../../shared/section-page.component';

type DetailKind = 'models' | 'evaluations' | 'fine-tune-runs' | 'quantization-runs' | 'data-policies';
interface DetailSpec {
  readonly name: string;
  readonly loader: SystemLoaderName;
  readonly idKey: string;
  readonly fields: readonly SystemFieldDefinition[];
}

const statusFields = [
  { key: 'status', label: 'Trạng thái' }, { key: 'jobId', label: 'Công việc nền' },
  { key: 'createdAt', label: 'Tạo lúc' }, { key: 'updatedAt', label: 'Cập nhật lúc' },
] as const;

const details: Record<DetailKind, DetailSpec> = {
  models: { name: 'Mô hình', loader: 'listModels', idKey: 'modelArtifactId', fields: [
    { key: 'family', label: 'Dòng mô hình' }, { key: 'status', label: 'Trạng thái' },
    { key: 'sourceRevision', label: 'Phiên bản nguồn' }, { key: 'artifactFormat', label: 'Định dạng' },
    { key: 'quantization', label: 'Lượng tử hóa' }, { key: 'licenseName', label: 'Giấy phép' },
    { key: 'licenseAccepted', label: 'Đã chấp nhận giấy phép' }, { key: 'sha256', label: 'Checksum' },
  ] },
  evaluations: { name: 'Lượt đánh giá', loader: 'listEvaluations', idKey: 'evaluationRunId', fields: [
    ...statusFields, { key: 'candidateArtifactId', label: 'Mã mô hình được đánh giá' }, { key: 'runType', label: 'Loại đánh giá' },
    { key: 'scorecard.complete', label: 'Đủ bộ chỉ số' },
    { key: 'scorecard.quality.accuracy', label: 'Độ chính xác' },
    { key: 'scorecard.quality.citationPrecision', label: 'Độ chính xác trích dẫn' },
    { key: 'scorecard.quality.refusalCorrectness', label: 'Độ chính xác khi từ chối' },
    { key: 'scorecard.quality.vietnameseQuality', label: 'Chất lượng tiếng Việt' },
    { key: 'scorecard.resource.peakVramMb', label: 'VRAM đỉnh (MB)' },
    { key: 'scorecard.resource.tokensPerSecond', label: 'Token/giây' },
    { key: 'scorecard.resource.p95LatencyMs', label: 'Độ trễ p95 (ms)' },
    { key: 'scorecard.resource.loadTimeMs', label: 'Thời gian nạp (ms)' },
  ] },
  'fine-tune-runs': { name: 'Lượt tinh chỉnh', loader: 'listFineTuneRuns', idKey: 'fineTuneRunId', fields: [
    ...statusFields, { key: 'baseArtifactId', label: 'Mô hình gốc' }, { key: 'method', label: 'Phương pháp' },
  ] },
  'quantization-runs': { name: 'Lượt lượng tử hóa', loader: 'listQuantizationRuns', idKey: 'quantizationRunId', fields: [
    ...statusFields, { key: 'inputArtifactId', label: 'Mô hình đầu vào' }, { key: 'quantizationMethod', label: 'Phương pháp' },
  ] },
  'data-policies': { name: 'Chính sách dữ liệu', loader: 'listDataPolicies', idKey: 'policyId', fields: [
    { key: 'policyKey', label: 'Khóa chính sách' }, { key: 'scopeType', label: 'Phạm vi' },
    { key: 'status', label: 'Trạng thái bản mới nhất' }, { key: 'revisionNo', label: 'Phiên bản mới nhất' },
    { key: 'retentionDays', label: 'Số ngày lưu giữ' },
  ] },
};

export function displayDetailValue(value: unknown, key: string): string {
  for (const part of key.split('.')) {
    value = value !== null && typeof value === 'object' && Object.hasOwn(value, part)
      ? (value as Record<string, unknown>)[part] : undefined;
  }
  if (typeof value === 'boolean') return value ? 'Có' : 'Không';
  if (typeof value === 'number' && Number.isFinite(value)) return String(value);
  if (typeof value === 'string' && value.trim()) return value;
  return 'Chưa có dữ liệu';
}

@Component({
  selector: 'app-machine-catalog-inspector',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [SystemSectionPageComponent, DialogModule],
  templateUrl: './catalog-inspector.page.html',
  styles: [`
    .catalog-controls { display:flex; align-items:center; flex-wrap:wrap; gap:.65rem; margin-block:.5rem 1rem; }
    .catalog-controls select { max-width:100%; padding:.45rem; color:var(--text-color, inherit); background:var(--surface-card, transparent); }
    .catalog-data { display:grid; grid-template-columns:minmax(8rem, 1fr) 2fr; gap:.65rem; }
    .catalog-data dd { margin:0; overflow-wrap:anywhere; }
  `],
})
export class CatalogInspectorPage {
  private readonly route = inject(ActivatedRoute);
  private readonly http = inject(HttpClient);
  private readonly destroy = inject(DestroyRef);
  private epoch = 0;
  readonly dashboard = viewChild(SystemSectionPageComponent);
  readonly kinds = this.route.snapshot.data['detailKinds'] as readonly DetailKind[];
  readonly sections = computed(() => this.kinds.map(kind => {
    const spec = details[kind];
    const rows = this.dashboard()?.panelViews().find(view => view.panel.loader === spec.loader)?.rows ?? [];
    return { kind, name: spec.name, ids: rows.map(row => row[spec.idKey]).filter(id => /^[0-9a-f-]{36}$/i.test(id)) };
  }));
  readonly open = signal(false);
  readonly current = signal<DetailSpec | null>(null);
  readonly detail = signal<unknown>(null);
  readonly error = signal('');
  readonly loading = signal(false);
  readonly display = displayDetailValue;

  show(kind: DetailKind, id: string): void {
    if (!this.sections().some(section => section.kind === kind && section.ids.includes(id))) return;
    const epoch = ++this.epoch;
    this.open.set(true); this.current.set(details[kind]); this.detail.set(null); this.error.set(''); this.loading.set(true);
    if (!environment.machineServiceConfigured || environment.machineServiceUrl !== '') {
      this.loading.set(false); this.error.set('Chưa có kết nối cùng địa chỉ với dịch vụ AI.'); return;
    }
    this.http.get<{ data: unknown }>(`/api/v1/${kind}/${encodeURIComponent(id)}`)
      .pipe(takeUntilDestroyed(this.destroy)).subscribe({
        next: ({ data }) => {
          if (epoch === this.epoch) { this.detail.set(data); this.loading.set(false); }
        },
        error: error => {
          if (epoch === this.epoch) { this.error.set(describeMachineProblem(error, 'Không tải được thông tin chi tiết.')); this.loading.set(false); }
        },
      });
  }

  close(): void {
    this.epoch++; this.open.set(false); this.detail.set(null); this.loading.set(false);
  }
}

/** Same-origin read-only detail shell attached to existing section data. */
export function catalogRoute(data: SystemSectionData, detailKinds: readonly DetailKind[]): Route {
  return { path: '', component: CatalogInspectorPage, data: { ...data, detailKinds } };
}
