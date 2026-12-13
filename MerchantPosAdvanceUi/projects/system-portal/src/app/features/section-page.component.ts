import { Component, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { PortalStateComponent, toDisplayErrorMessage } from '@pos-advance/shared';
import { MachineServiceNotConfiguredError, SystemApiService } from '../core/system-api.service';

/**
 * Tên loader không tham số có contract GET thật.
 * Union tường minh thay keyof để không gọi nhầm method cần tham số (L-01).
 */
export type SystemLoaderName =
  | 'listPermissions'
  | 'listSystemCategories'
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

type PanelState = 'loading' | 'blocked' | 'denied' | 'error' | 'empty' | 'ready';

/** Trạng thái hiển thị của một khối dữ liệu sau khi tải. */
interface PanelView {
  readonly panel: SystemSectionPanel;
  readonly state: PanelState;
  readonly errorMessage: string;
  /** Hàng dữ liệu đã lọc theo whitelist; khối tổng hợp là một hàng duy nhất. */
  readonly rows: readonly Readonly<Record<string, string>>[];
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
  if (isRecord(data) && Array.isArray(data['content'])) {
    return data['content'];
  }
  return data;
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

/**
 * Trang khu vực dùng chung cho System Portal.
 * Mỗi panel gọi một contract GET thật và hiển thị bảng theo whitelist
 * trường; khu vực chưa có contract hiển thị BLOCKED_BACKEND_ENDPOINT.
 * Empty-check đúng envelope data/meta và Spring Page content.
 */
@Component({
  selector: 'app-system-section-page',
  standalone: true,
  imports: [PortalStateComponent],
  template: `
    <h1>{{ section.title }}</h1>
    <p>{{ section.description }}</p>
    @if (!section.panels?.length) {
      <pos-portal-state
        kind="blocked"
        title="Chưa có contract Backend"
        description="Chức năng này chờ Backend/Machine Service công bố contract đọc thật; giao diện không hiển thị dữ liệu giả."
      />
    }
    @for (view of panelViews(); track view.panel.loader) {
      <section class="section-panel">
        <h2>{{ view.panel.title }}</h2>
        @switch (view.state) {
          @case ('loading') {
            <pos-portal-state kind="loading" title="Đang tải" description="Đang gọi Backend." />
          }
          @case ('blocked') {
            <pos-portal-state
              kind="blocked"
              title="Chưa có contract Backend"
              description="Machine Service chưa được Gateway map route cho System Portal."
            />
          }
          @case ('denied') {
            <pos-portal-state kind="error" title="Không có quyền truy cập" description="Backend từ chối quyền cho khu vực này trong ngữ cảnh hiện tại." />
          }
          @case ('error') {
            <pos-portal-state kind="error" title="Không tải được dữ liệu" [description]="view.errorMessage" />
          }
          @case ('empty') {
            <pos-portal-state kind="empty" title="Chưa có dữ liệu" description="Backend trả về danh sách rỗng." />
          }
          @default {
            <table class="section-table">
              <thead>
                <tr>
                  @for (field of view.panel.fields; track field.key) {
                    <th scope="col">{{ field.label }}</th>
                  }
                </tr>
              </thead>
              <tbody>
                @for (row of view.rows; track $index) {
                  <tr>
                    @for (field of view.panel.fields; track field.key) {
                      <td>{{ row[field.key] ?? '—' }}</td>
                    }
                  </tr>
                }
              </tbody>
            </table>
          }
        }
      </section>
    }
  `,
  styles: [`
    .section-panel { margin-top: 1.5rem; }
    .section-table {
      width: 100%;
      border-collapse: collapse;
      border: 1px solid var(--color-border-subtle);
      background: var(--color-surface);
      color: var(--color-text-primary);
    }
    .section-table th,
    .section-table td {
      padding: 0.5rem 0.75rem;
      border-bottom: 1px solid var(--color-border-subtle);
      text-align: left;
      overflow-wrap: anywhere;
    }
    .section-table th { color: var(--color-text-secondary); }
  `],
})
export class SystemSectionPageComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly api = inject(SystemApiService);

  readonly section = this.route.snapshot.data as SystemSectionData;
  readonly panelViews = signal<readonly PanelView[]>([]);

  ngOnInit(): void {
    const panels = this.section.panels ?? [];
    this.panelViews.set(
      panels.map((panel) => ({ panel, state: 'loading', errorMessage: '', rows: [] })),
    );
    panels.forEach((panel, index) => this.loadPanel(panel, index));
  }

  /** Tải một panel độc lập; lỗi một panel không che dữ liệu panel khác. */
  private loadPanel(panel: SystemSectionPanel, index: number): void {
    this.api[panel.loader]().subscribe({
      next: (data) => {
        const rows = toWhitelistedRows(data, panel.fields);
        this.updatePanel(index, {
          panel,
          state: rows.length === 0 ? 'empty' : 'ready',
          errorMessage: '',
          rows,
        });
      },
      error: (error: unknown) => {
        const blocked = error instanceof MachineServiceNotConfiguredError;
        const status = (error as { status?: number })?.status;
        this.updatePanel(index, {
          panel,
          state: blocked ? 'blocked' : status === 401 || status === 403 ? 'denied' : 'error',
          errorMessage: blocked ? '' : toDisplayErrorMessage(error),
          rows: [],
        });
      },
    });
  }

  /** Cập nhật trạng thái một panel theo vị trí khai báo. */
  private updatePanel(index: number, view: PanelView): void {
    this.panelViews.update((views) =>
      views.map((current, position) => (position === index ? view : current)),
    );
  }
}
