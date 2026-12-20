import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { map, Observable, throwError } from 'rxjs';
import { environment } from '../../../core/environment';

interface Envelope<T> { data: T }
export interface MachineList<T> { items: readonly T[]; pagination: { total: number | null; hasNext: boolean } }
export interface MachineJob {
  jobId: string; jobType: string; status: string; ownerModule: string; attemptNo: number;
  progressPercent: number; errorCode: string | null; version: number; updatedAt: string;
  maxAttempts?: number; leaseExpiresAt?: string | null; createdAt?: string;
}
export interface JobAttempt {
  attemptNo: number; status: string; errorCode: string | null; retryable: boolean; nextRetryAt: string | null;
}
export interface DeadLetter { deadLetterId: string; jobId: string | null; eventId: string; topic: string; errorCode: string; createdAt: string }
export type JobAction = 'retry' | 'cancel';

export function allowedJobActions(status: string): readonly JobAction[] {
  // Intentionally narrower than server transitions: don't retry queued or in-flight work.
  if (status === 'FAILED' || status === 'RETRY_SCHEDULED') return ['retry', 'cancel'];
  if (status === 'RUNNING' || status === 'QUEUED') return ['cancel'];
  return [];
}

@Injectable({ providedIn: 'root' })
export class MachineJobsApi {
  private readonly http = inject(HttpClient);

  jobs(status: string): Observable<MachineList<MachineJob>> {
    let params = new HttpParams().set('limit', 50);
    if (status) params = params.set('status', status);
    return this.get<MachineList<MachineJob>>('jobs', params);
  }
  deadLetters(): Observable<MachineList<DeadLetter>> {
    return this.get<MachineList<DeadLetter>>('admin/jobs/dead-letters', new HttpParams().set('limit', 50));
  }
  job(id: string): Observable<MachineJob> { return this.get<MachineJob>('jobs/' + encodeURIComponent(id)); }
  attempts(id: string): Observable<readonly JobAttempt[]> {
    return this.get<{ attempts: readonly JobAttempt[] }>('jobs/' + encodeURIComponent(id) + '/attempts')
      .pipe(map(value => value.attempts));
  }
  command(job: MachineJob, action: JobAction, reason: string): Observable<MachineJob> {
    if (!this.configured()) return this.blocked();
    return this.http.post<Envelope<MachineJob>>(
      '/api/v1/jobs/' + encodeURIComponent(job.jobId) + '/' + action,
      { expectedVersion: job.version, reason },
    ).pipe(map(response => response.data));
  }
  private get<T>(path: string, params?: HttpParams): Observable<T> {
    if (!this.configured()) return this.blocked();
    return this.http.get<Envelope<T>>('/api/v1/' + path, { params }).pipe(map(response => response.data));
  }
  private configured(): boolean { return environment.machineServiceConfigured && environment.machineServiceUrl === ''; }
  private blocked(): Observable<never> {
    return throwError(() => new Error('Chưa có kết nối cùng địa chỉ với dịch vụ AI.'));
  }
}
