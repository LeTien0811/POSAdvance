import { DatePipe, DecimalPipe } from '@angular/common';
import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { describeMachineProblem } from '@pos-advance/shared';
import { DialogModule } from 'primeng/dialog';
import { environment } from '../../../core/environment';
import { SystemSectionPageComponent } from '../../../shared/section-page.component';

interface WorkerDetail {
  readonly workerSubject: string;
  readonly kind: string;
  readonly status: string;
  readonly label: string;
  readonly reason: string;
  readonly desiredState: string;
  readonly desiredReason: string | null;
  readonly workerHealth: string;
  readonly modelReadiness: string;
  readonly modelRevision: string | null;
  readonly degradedReason: string | null;
  readonly lastHeartbeatAt: string | null;
  readonly heartbeatAgeSeconds: number | null;
  readonly supportedTasks: readonly string[];
  readonly capacityInUse: number;
  readonly capacityTotal: number;
  readonly cpuPercent: number | null;
  readonly gpuPercent: number | null;
  readonly vramUsedMb: number | null;
  readonly vramTotalMb: number | null;
}

@Component({
  selector: 'app-machine-runtime',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [SystemSectionPageComponent, DialogModule, DatePipe, DecimalPipe],
  templateUrl: './runtime.page.html',
  styles: [`
    .worker-lookup { display: flex; flex-wrap: wrap; gap: .65rem; align-items: center; margin-bottom: 1rem; }
    .worker-lookup select { max-width: 100%; padding: .45rem; color: var(--text-color, inherit); background: var(--surface-card, transparent); }
    .worker-details { display: grid; grid-template-columns: minmax(8rem, 1fr) 2fr; gap: .65rem; }
    .worker-details dd { margin: 0; overflow-wrap: anywhere; }
  `],
})
export class MachineRuntimePage {
  private readonly http = inject(HttpClient);
  private readonly destroy = inject(DestroyRef);
  private epoch = 0;
  readonly dashboard = viewChild(SystemSectionPageComponent);
  readonly workerIds = computed(() => (this.dashboard()?.panelViews()
    .find(view => view.panel.loader === 'listWorkers')?.rows ?? [])
    .map(row => row['workerSubject']).filter(id => !!id && id !== '—'));
  readonly selected = signal('');
  readonly open = signal(false);
  readonly loading = signal(false);
  readonly detail = signal<WorkerDetail | null>(null);
  readonly error = signal('');

  show(subject: string): void {
    if (!this.workerIds().includes(subject)) return;
    const epoch = ++this.epoch;
    this.open.set(true); this.detail.set(null); this.error.set(''); this.loading.set(true);
    if (!environment.machineServiceConfigured || environment.machineServiceUrl !== '') {
      this.loading.set(false);
      this.error.set('Chưa có kết nối cùng địa chỉ với dịch vụ AI.');
      return;
    }
    this.http.get<{ data: WorkerDetail }>('/api/v1/runtime/workers/' + encodeURIComponent(subject))
      .pipe(takeUntilDestroyed(this.destroy)).subscribe({
        next: ({ data }) => {
          if (epoch !== this.epoch) return;
          this.loading.set(false); this.detail.set(data);
        },
        error: error => {
          if (epoch !== this.epoch) return;
          this.loading.set(false);
          this.error.set(describeMachineProblem(error, 'Không tải được chi tiết tiến trình AI.'));
        },
      });
  }

  close(): void {
    this.epoch++;
    this.open.set(false); this.detail.set(null); this.error.set('');
  }
}
