import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { DialogModule } from 'primeng/dialog';
import { describeMachineProblem } from '@pos-advance/shared';
import { SystemSessionService } from '../../../core/system-session.service';
import { DeadLetter, JobAction, JobAttempt, MachineJob, MachineJobsApi, allowedJobActions } from './jobs-api.service';

@Component({
  selector: 'app-machine-jobs',
  standalone: true,
  imports: [DatePipe, FormsModule, DialogModule],
  templateUrl: './jobs.page.html',
  styleUrl: './jobs.page.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MachineJobsPage {
  private readonly api = inject(MachineJobsApi);
  private readonly session = inject(SystemSessionService);
  private readonly destroy = inject(DestroyRef);
  private listEpoch = 0;
  private detailEpoch = 0;

  readonly statuses = ['QUEUED', 'RUNNING', 'RETRY_SCHEDULED', 'FAILED', 'DEAD_LETTER', 'SUCCEEDED', 'CANCEL_REQUESTED', 'CANCELLED'];
  readonly status = signal('');
  readonly jobs = signal<readonly MachineJob[]>([]);
  readonly total = signal<number | null>(null);
  readonly jobsLoading = signal(false);
  readonly jobsError = signal('');
  readonly deadLetters = signal<readonly DeadLetter[]>([]);
  readonly deadLetterTotal = signal<number | null>(null);
  readonly deadLetterLoading = signal(false);
  readonly deadLetterError = signal('');
  readonly deadLetterLoaded = signal(false);
  readonly selectedId = signal('');
  readonly job = signal<MachineJob | null>(null);
  readonly attempts = signal<readonly JobAttempt[]>([]);
  readonly attemptsLoading = signal(false);
  readonly detailError = signal('');
  readonly attemptsError = signal('');
  readonly detailLoading = signal(false);
  readonly action = signal<JobAction | null>(null);
  readonly reason = signal('');
  readonly submitting = signal(false);
  readonly commandError = signal('');
  readonly message = signal('');
  private readonly jobGrants = computed(() => this.session.views().find(view => view.id === "AI_JOBS")?.actions ?? []);
  readonly canReadDlq = computed(() => this.jobGrants().includes("READ_DLQ"));
  readonly actions = computed(() => {
    const job = this.job();
    return job ? allowedJobActions(job.status).filter(action =>
      this.jobGrants().includes(action.toUpperCase())) : [];
  });

  constructor() { this.loadJobs(); }

  loadJobs(): void {
    const epoch = ++this.listEpoch;
    this.jobsLoading.set(true); this.jobsError.set('');
    this.api.jobs(this.status()).pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next: page => {
        if (epoch !== this.listEpoch) return;
        this.jobs.set(page.items); this.total.set(page.pagination.total); this.jobsLoading.set(false);
      },
      error: error => {
        if (epoch !== this.listEpoch) return;
        this.jobs.set([]); this.total.set(null); this.jobsLoading.set(false);
        this.jobsError.set(describeMachineProblem(error, 'Không tải được công việc nền.'));
      },
    });
  }

  loadDeadLetters(): void {
    if (!this.canReadDlq() || this.deadLetterLoading()) return;
    this.deadLetterLoading.set(true); this.deadLetterError.set('');
    this.api.deadLetters().pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next: page => {
        this.deadLetters.set(page.items); this.deadLetterTotal.set(page.pagination.total);
        this.deadLetterLoading.set(false); this.deadLetterLoaded.set(true);
      },
      error: error => {
        this.deadLetterLoading.set(false); this.deadLetterLoaded.set(false);
        this.deadLetterError.set(describeMachineProblem(error, 'Không tải được hàng chờ lỗi.'));
      },
    });
  }

  openJob(id: string, preserveMessage = false): void {
    if (this.submitting()) return;
    const epoch = ++this.detailEpoch;
    if (!preserveMessage) this.message.set('');
    this.selectedId.set(id); this.job.set(null); this.attempts.set([]);
    this.detailError.set(''); this.attemptsError.set(''); this.detailLoading.set(true);
    this.api.job(id).pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next: job => {
        if (epoch !== this.detailEpoch) return;
        this.job.set(job); this.detailLoading.set(false); this.attemptsLoading.set(true);
        this.api.attempts(id).pipe(takeUntilDestroyed(this.destroy)).subscribe({
          next: attempts => { if (epoch === this.detailEpoch) { this.attempts.set(attempts); this.attemptsLoading.set(false); } },
          error: error => {
            if (epoch === this.detailEpoch) { this.attemptsLoading.set(false); this.attemptsError.set(describeMachineProblem(error, 'Không tải được các lần thử.')); }
          },
        });
      },
      error: error => {
        if (epoch !== this.detailEpoch) return;
        this.detailLoading.set(false); this.detailError.set(describeMachineProblem(error, 'Không tải được chi tiết công việc.'));
      },
    });
  }

  closeDetail(): void {
    if (this.submitting() || this.action()) return;
    this.detailEpoch++; this.selectedId.set(''); this.job.set(null);
  }

  confirm(action: JobAction): void {
    if (!this.actions().includes(action)) return;
    this.reason.set(''); this.commandError.set(''); this.action.set(action);
  }

  dismiss(): void {
    if (!this.submitting()) this.action.set(null);
  }

  submit(): void {
    const job = this.job();
    const action = this.action();
    const reason = this.reason().trim();
    if (!job || !action || this.submitting() || !this.actions().includes(action) || !reason || reason.length > 200) return;
    this.commandError.set(''); this.submitting.set(true);
    this.api.command(job, action, reason).pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next: updated => {
        this.submitting.set(false); this.action.set(null);
        this.message.set(updated.status === 'CANCEL_REQUESTED'
          ? 'Đã gửi yêu cầu hủy; chờ tiến trình xác nhận.'
          : 'Dịch vụ AI đã tiếp nhận thao tác.');
        this.loadJobs(); this.openJob(job.jobId, true);
      },
      error: error => {
        this.submitting.set(false);
        this.commandError.set(describeMachineProblem(error, 'Thao tác chưa được xác nhận. Hãy tải lại trạng thái.'));
      },
    });
  }

  reviewLatest(): void {
    const id = this.selectedId();
    this.dismiss();
    if (id) this.openJob(id);
  }

  statusLabel(status: string): string {
    const labels: Record<string, string> = {
      QUEUED: 'Đang chờ', RUNNING: 'Đang chạy', RETRY_SCHEDULED: 'Đã lên lịch thử lại',
      FAILED: 'Thất bại', DEAD_LETTER: 'Hàng chờ lỗi', SUCCEEDED: 'Hoàn tất',
      CANCEL_REQUESTED: 'Đang yêu cầu hủy', CANCELLED: 'Đã hủy',
    };
    return labels[status] ?? status;
  }
}
