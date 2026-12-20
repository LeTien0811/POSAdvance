import { Component, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute } from '@angular/router';
import { Subscription } from 'rxjs';
import { describeMachineProblem, PortalStateComponent, toDisplayErrorMessage } from '@pos-advance/shared';
import { MachineServiceNotConfiguredError, SystemApiService } from '../core/system-api.service';

/**
 * Tên loader không tham số có contract GET thật.
 * Union tường minh thay keyof để không gọi nhầm method cần tham số (L-01).
 */
export type SystemLoaderName =
  | 'listPermissions'
  | 'listModels'
  | 'listRuntimeInstances'
  | 'gpuQueueSummary'
  | 'jobSummary'
  | 'listJobs'
  | 'listDeadLetters'
  | 'aiPipelineObservability'
  | 'aiAvailability'
  | 'listWorkers'
  | 'listRules'
  | 'listLegalDocuments'
  | 'listEvaluations'
  | 'listFineTuneRuns'
  | 'listQuantizationRuns'
  | 'listDataPolicies';

/** Một trường được phép hiển thị, khai báo theo DTO contract thật. */
export interface SystemFieldDefinition {
  readonly key: string;
  readonly label: string;
}

/** Một khối dữ liệu trong khu vực: một loader, một whitelist trường. */
export interface SystemSectionPanel {
  readonly title: string;
  readonly loader: SystemLoaderName;
  readonly fields: readonly SystemFieldDefinition[];
}

/** Mô tả một khu vực quản trị hệ thống khai báo trong route data. */
export interface SystemSectionData {
  readonly title: string;
  readonly description: string;
  /** Vắng mặt nghĩa là chưa có contract GET thật: hiển thị blocked. */
  readonly panels?: readonly SystemSectionPanel[];
}

interface MachineListPage {
  readonly limit: number;
  readonly offset: number;
  readonly hasNext: boolean;
}

type PanelState = 'loading' | 'blocked' | 'denied' | 'error' | 'empty' | 'ready';

/** Trạng thái hiển thị của một khối dữ liệu sau khi tải. */
interface PanelView {
  readonly panel: SystemSectionPanel;
  readonly state: PanelState;
  readonly errorMessage: string;
  /** Hàng dữ liệu đã lọc theo whitelist; khối tổng hợp là một hàng duy nhất. */
  readonly rows: readonly Readonly<Record<string, string>>[];
  readonly page?: MachineListPage;
}

/** Kiểm tra một giá trị có phải object thường hay không. */
function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

/**
 * Bóc envelope theo contract thật:
 * - Machine Service: { data, meta: { traceId } }.
 * - Java ApiResponse: { success, message, data } chứa Spring Page.
 * - Spring Page trực tiếp: { content, totalElements, ... }.
 * Trả về danh sách hàng hoặc object tổng hợp; null nếu không nhận diện được.
 */
function unwrapPayload(payload: unknown): unknown {
  if (!isRecord(payload)) {
    return payload;
  }
  const data = 'data' in payload ? payload['data'] : payload;
  if (isRecord(data)) {
    if (Array.isArray(data['items'])) return data['items'];
    if (Array.isArray(data['content'])) return data['content'];
  }
  return data;
}

function machineListPage(payload: unknown): MachineListPage | undefined {
  const data = isRecord(payload) ? payload['data'] : null;
  const page = isRecord(data) ? data['pagination'] : null;
  if (!isRecord(page)) return undefined;
  const { limit, offset, hasNext } = page;
  return typeof limit === 'number' && Number.isInteger(limit) && limit > 0
    && typeof offset === 'number' && Number.isInteger(offset) && offset >= 0
    && typeof hasNext === 'boolean' ? { limit, offset, hasNext } : undefined;
}

/** Định dạng một giá trị vô hướng để hiển thị; giá trị phức tạp bị bỏ qua. */
function displayValue(value: unknown): string | null {
  if (typeof value === 'string') return value;
  if (typeof value === 'number' || typeof value === 'boolean') return String(value);
  return null;
}

/**
 * Lọc hàng theo whitelist trường của panel.
 * Chỉ trường đã khai báo theo contract mới hiển thị, không dump JSON thô
 * và không lộ trường Backend trả thừa (M-01).
 */
function toWhitelistedRows(
  payload: unknown,
  fields: readonly SystemFieldDefinition[],
): readonly Readonly<Record<string, string>>[] {
  const unwrapped = unwrapPayload(payload);
  const items = Array.isArray(unwrapped) ? unwrapped : isRecord(unwrapped) ? [unwrapped] : [];
  return items.filter(isRecord).map((item) => {
    const row: Record<string, string> = {};
    for (const field of fields) {
      const value = displayValue(item[field.key]);
      if (value !== null) {
        row[field.key] = value;
      }
    }
    return row;
  });
}

const SUMMARY_LOADERS: ReadonlySet<SystemLoaderName> = new Set([
  'jobSummary',
  'aiPipelineObservability',
  'gpuQueueSummary',
  'aiAvailability',
]);

const NUMERIC_FIELD_KEYS: ReadonlySet<string> = new Set([
  'queued',
  'running',
  'failed',
  'completed',
  'failedJobs',
  'queuedJobs',
  'outboxLag',
  'consumerLag',
  'gpuQueueDepth',
  'p95LatencyMs',
  'sortOrder',
  'peakVramMb',
  'activeLeases',
  'attemptNo',
  'progressPercent',
  'cpuPercent',
  'gpuPercent',
  'vramUsedMb',
  'latestRevisionNo',
  'revisionNo',
]);

const STATUS_FIELD_KEYS: ReadonlySet<string> = new Set(['status', 'state', 'latestStatus', 'latestReviewStatus']);

/** Trả về class ngữ nghĩa cho nhãn trạng thái (luôn kèm văn bản, không chỉ màu sắc). */
function statusClassForValue(value: string | undefined): string {
  const normalized = (value ?? '').toUpperCase();
  if (['ACTIVE', 'READY', 'ONLINE', 'RUNNING', 'COMPLETED', 'APPROVED', 'HEALTHY', 'PUBLISHED'].includes(normalized)) {
    return 'pos-status pos-status--success';
  }
  if (['PENDING', 'PENDING_REVIEW', 'QUEUED', 'BUSY', 'SLEEPING', 'DEGRADED', 'DRAFT', 'MAINTENANCE'].includes(normalized)) {
    return 'pos-status pos-status--warning';
  }
  if (['FAILED', 'ERROR', 'OFFLINE', 'REVOKED', 'CANCELLED', 'REJECTED', 'INACTIVE'].includes(normalized)) {
    return 'pos-status pos-status--error';
  }
  return 'pos-status';
}

/**
 * Trang khu vực dùng chung cho System Portal.
 * Mỗi panel gọi một contract GET thật và hiển thị bảng hoặc thẻ tổng hợp
 * theo whitelist trường; khu vực chưa có contract hiển thị BLOCKED_BACKEND_ENDPOINT.
 * Empty-check đúng envelope data/meta và Spring Page content.
 */
@Component({
  selector: 'app-system-section-page',
  standalone: true,
  imports: [PortalStateComponent],
  template: `
    <header class="section-header">
      <div>
        <h1 class="section-header__title">{{ section.title }}</h1>
        <p class="section-header__description">{{ section.description }}</p>
      </div>
      @if (section.panels?.length) {
        <div class="section-header__actions">
          <ng-content select="[section-header-actions]" />
          <button type="button" class="btn-sm btn-secondary" (click)="reloadAll()">
            <i class="pi pi-refresh" aria-hidden="true"></i>
            <span>Tải lại dữ liệu</span>
          </button>
        </div>
      }
    </header>
    <ng-content select="[section-notice]" />

    @if (!section.panels?.length) {
      <div class="section-panel">
        <pos-portal-state
          kind="blocked"
          title="Chưa có contract Backend"
          description="Chức năng này chờ Backend/Machine Service công bố contract đọc thật; giao diện không hiển thị dữ liệu giả."
        />
      </div>
    }

    @for (view of panelViews(); track view.panel.loader; let i = $index) {
      <section class="section-panel pos-surface">
        <div class="section-panel__header">
          <div class="section-panel__heading">
            <h2 class="section-panel__title">{{ view.panel.title }}</h2>
            @if (view.state === 'ready' && !isSummaryPanel(view)) {
              <span class="section-panel__count">{{ view.rows.length }} bản ghi</span>
            }
          </div>
          <button
            type="button"
            class="btn-sm btn-tertiary"
            [disabled]="view.state === 'loading'"
            (click)="reloadPanel(i)"
          >
            Làm mới
          </button>
        </div>

        <div class="section-panel__body">
          @switch (view.state) {
            @case ('loading') {
              <pos-portal-state kind="loading" title="Đang tải dữ liệu" description="Đang truy vấn Backend theo hợp đồng hiện hành." />
            }
            @case ('blocked') {
              <pos-portal-state
                kind="blocked"
                title="Chưa có contract Backend"
                description="Machine Service chưa được Gateway map route cho System Portal."
              />
            }
            @case ('denied') {
              <pos-portal-state
                kind="error"
                title="Không có quyền truy cập"
                description="Backend từ chối quyền cho khu vực này trong ngữ cảnh hiện tại."
                code="ACCESS_DENIED"
              />
            }
            @case ('error') {
              <pos-portal-state kind="error" title="Không tải được dữ liệu" [description]="view.errorMessage" />
            }
            @case ('empty') {
              <pos-portal-state kind="empty" title="Chưa có dữ liệu" description="Backend trả về danh sách rỗng." />
            }
            @default {
              @if (isSummaryPanel(view)) {
                <dl class="summary-grid">
                  @for (field of view.panel.fields; track field.key) {
                    <div class="summary-card">
                      <dt class="pos-kpi-label">{{ field.label }}</dt>
                      <dd class="summary-card__value" [class.summary-card__value--numeric]="isNumericField(field.key)">
                        @if (isStatusField(field.key) && view.rows[0]?.[field.key]) {
                          <span [class]="statusClass(view.rows[0]?.[field.key])">{{ view.rows[0]?.[field.key] }}</span>
                        } @else {
                          {{ view.rows[0]?.[field.key] ?? '-' }}
                        }
                      </dd>
                    </div>
                  }
                </dl>
              } @else {
                <div class="section-table-scroll">
                  <table class="section-table">
                    <thead>
                      <tr>
                        @for (field of view.panel.fields; track field.key) {
                          <th scope="col" [class.is-numeric]="isNumericField(field.key)">{{ field.label }}</th>
                        }
                      </tr>
                    </thead>
                    <tbody>
                      @for (row of view.rows; track $index) {
                        <tr>
                          @for (field of view.panel.fields; track field.key) {
                            <td [class.is-numeric]="isNumericField(field.key)">
                              @if (isStatusField(field.key) && row[field.key]) {
                                <span [class]="statusClass(row[field.key])">{{ row[field.key] === 'PENDING_REVIEW' ? 'Chờ duyệt' : row[field.key] }}</span>
                              } @else {
                                {{ row[field.key] ?? '-' }}
                              }
                            </td>
                          }
                        </tr>
                      }
                    </tbody>
                  </table>
                </div>
              }
            }
          }
          @if (view.page; as page) {
            @if (page.offset > 0 || page.hasNext) {
              <nav class="section-header__actions section-panel__pagination" aria-label="Phân trang văn bản pháp lý">
                <button class="btn-sm btn-secondary" type="button" [disabled]="page.offset === 0"
                  (click)="loadLegalPage(i, page.offset - page.limit)">Trang trước</button>
                <span>Trang {{ page.offset / page.limit + 1 }}</span>
                <button class="btn-sm btn-secondary" type="button" [disabled]="!page.hasNext"
                  (click)="loadLegalPage(i, page.offset + page.limit)">Trang sau</button>
              </nav>
            }
          }
        </div>
      </section>
    }
  `,
  styles: [`
    .section-header {
      display: flex;
      flex-wrap: wrap;
      align-items: flex-start;
      justify-content: space-between;
      gap: 1rem;
      padding-bottom: 1.25rem;
      border-bottom: 1px solid var(--border-subtle, var(--color-border-subtle));
    }
    .section-header__actions { display: flex; flex-wrap: wrap; gap: .5rem; }
    .section-panel__pagination { align-items: center; margin-top: .75rem; }
    .section-header__title {
      margin: 0;
      font-size: var(--text-h2, 1.5rem);
      font-weight: 700;
      line-height: 1.3;
      color: var(--text-primary, var(--color-text-primary));
    }
    .section-header__description {
      margin: 0.375rem 0 0 0;
      font-size: var(--text-small, 0.875rem);
      line-height: 1.5;
      color: var(--text-muted, var(--color-text-secondary));
      max-width: 68ch;
    }
    .section-panel {
      margin-top: 1.25rem;
      overflow: hidden;
    }
    .section-panel__header {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: 0.75rem;
      padding: 0.875rem 1.25rem;
      border-bottom: 1px solid var(--border-subtle, var(--color-border-subtle));
      background: var(--surface-card, var(--color-surface));
    }
    .section-panel__heading {
      display: flex;
      align-items: baseline;
      gap: 0.625rem;
      min-width: 0;
    }
    .section-panel__title {
      margin: 0;
      font-size: 1rem;
      font-weight: 600;
      color: var(--text-primary, var(--color-text-primary));
    }
    .section-panel__count {
      font-size: var(--text-xs, 0.75rem);
      font-family: var(--font-mono, monospace);
      font-variant-numeric: tabular-nums;
      color: var(--text-muted, var(--color-text-secondary));
    }
    .section-panel__body {
      padding: 1.25rem;
    }
    .summary-grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(11rem, 1fr));
      gap: 0.875rem;
      margin: 0;
    }
    .summary-card {
      padding: 1rem;
      border: 1px solid var(--border-subtle, var(--color-border-subtle));
      border-radius: var(--radius-btn, 0.5rem);
      background: var(--surface-ground, var(--color-canvas));
      display: flex;
      flex-direction: column;
      gap: 0.375rem;
      min-width: 0;
    }
    .summary-card__value {
      margin: 0;
      font-size: 1.125rem;
      font-weight: 600;
      color: var(--text-primary, var(--color-text-primary));
      overflow-wrap: anywhere;
    }
    .summary-card__value--numeric {
      font-size: 1.5rem;
      font-weight: 700;
      font-family: var(--font-mono, monospace);
      font-variant-numeric: tabular-nums;
    }
    .section-table-scroll {
      width: 100%;
      overflow-x: auto;
      border: 1px solid var(--border-subtle, var(--color-border-subtle));
      border-radius: var(--radius-btn, 0.5rem);
    }
    .section-table {
      width: 100%;
      min-width: 36rem;
      border-collapse: collapse;
      background: var(--finpos-table-row-bg, var(--color-surface));
      color: var(--finpos-table-row-text, var(--color-text-primary));
      font-size: var(--text-small, 0.875rem);
    }
    .section-table th,
    .section-table td {
      padding: 0.6875rem 0.875rem;
      border-bottom: 1px solid var(--finpos-table-row-border, var(--color-border-subtle));
      text-align: left;
      overflow-wrap: anywhere;
      vertical-align: middle;
    }
    .section-table th {
      background: var(--finpos-table-header-bg, var(--color-surface-subtle));
      color: var(--finpos-table-header-text, var(--color-text-primary));
      font-size: 0.8125rem;
      font-weight: 600;
      white-space: nowrap;
    }
    .section-table tbody tr:last-child td {
      border-bottom: none;
    }
    .section-table tbody tr:hover {
      background: var(--finpos-table-row-hover-bg, var(--color-surface-subtle));
    }
    .section-table th.is-numeric,
    .section-table td.is-numeric {
      text-align: right;
      font-family: var(--font-mono, monospace);
      font-variant-numeric: tabular-nums;
      white-space: nowrap;
    }
  `],
})
export class SystemSectionPageComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly api = inject(SystemApiService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly pendingLoads = new Map<number, Subscription>();

  readonly section = this.route.snapshot.data as SystemSectionData;
  readonly panelViews = signal<readonly PanelView[]>([]);

  ngOnInit(): void {
    this.reloadAll();
  }

  /** Tải lại toàn bộ panel trong trang hiện tại. */
  reloadAll(): void {
    const panels = this.section.panels ?? [];
    this.panelViews.set(
      panels.map((panel) => ({ panel, state: 'loading', errorMessage: '', rows: [] })),
    );
    panels.forEach((panel, index) => this.loadPanel(panel, index));
  }

  /** Tải lại độc lập một panel theo vị trí. */
  reloadPanel(index: number): void {
    const panels = this.section.panels ?? [];
    const panel = panels[index];
    if (!panel) return;
    const offset = this.panelViews()[index]?.page?.offset ?? 0;
    this.updatePanel(index, { panel, state: 'loading', errorMessage: '', rows: [] });
    this.loadPanel(panel, index, offset);
  }

  loadLegalPage(index: number, offset: number): void {
    const panel = this.section.panels?.[index];
    if (panel?.loader !== 'listLegalDocuments' || offset < 0) return;
    this.updatePanel(index, { panel, state: 'loading', errorMessage: '', rows: [] });
    this.loadPanel(panel, index, offset);
  }

  isSummaryPanel(view: PanelView): boolean {
    return SUMMARY_LOADERS.has(view.panel.loader) && view.rows.length === 1;
  }

  isNumericField(key: string): boolean {
    return NUMERIC_FIELD_KEYS.has(key);
  }

  isStatusField(key: string): boolean {
    return STATUS_FIELD_KEYS.has(key);
  }

  statusClass(value: string | undefined): string {
    return statusClassForValue(value);
  }

  /** Tải một panel độc lập; lỗi một panel không che dữ liệu panel khác. */
  private loadPanel(panel: SystemSectionPanel, index: number, offset = 0): void {
    this.pendingLoads.get(index)?.unsubscribe();
    const legal = panel.loader === 'listLegalDocuments';
    const source = legal ? this.api.listLegalDocuments(offset) : this.api[panel.loader]();
    this.pendingLoads.set(index, source.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (data) => {
        const rows = toWhitelistedRows(data, panel.fields);
        this.updatePanel(index, {
          panel,
          state: rows.length === 0 ? 'empty' : 'ready',
          errorMessage: '',
          rows,
          page: legal ? machineListPage(data) : undefined,
        });
      },
      error: (error: unknown) => {
        const blocked = error instanceof MachineServiceNotConfiguredError;
        const status = (error as { status?: number })?.status;
        this.updatePanel(index, {
          panel,
          state: blocked ? 'blocked' : status === 401 || status === 403 ? 'denied' : 'error',
          errorMessage: blocked ? '' : panel.loader === 'listPermissions'
            ? toDisplayErrorMessage(error) : describeMachineProblem(error),
          rows: [],
        });
      },
    }));
  }

  /** Cập nhật trạng thái một panel theo vị trí khai báo. */
  private updatePanel(index: number, view: PanelView): void {
    this.panelViews.update((views) =>
      views.map((current, position) => (position === index ? view : current)),
    );
  }
}
