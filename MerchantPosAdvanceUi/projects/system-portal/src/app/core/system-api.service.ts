import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { normalizePageRequest, PageRequest } from '@pos-advance/shared';
import { Observable, throwError } from 'rxjs';
import { environment } from './environment';

/** Lỗi cấu hình khi Machine Service chưa được Gateway map route. */
export class MachineServiceNotConfiguredError extends Error {
  readonly code = 'BLOCKED_BACKEND_ENDPOINT';
  constructor() {
    super('Machine Service chưa được cấu hình route cho System Portal.');
  }
}

/**
 * API client của System Portal.
 * Chỉ gọi contract GET thật đã tồn tại: Java Backend
 * (/api/v1/categories/system, /api/v1/permissions) và Machine Service
 * (/api/v1/models, /jobs, /admin/jobs/dead-letters,
 * /admin/observability/ai-pipeline, /runtime...).
 * Contract v1.1 đã có GET list scoped cho rules, legal-documents,
 * evaluations, fine-tune-runs, quantization-runs, data-policies và
 * availability/workers (DEC-16.1); route internal/* không đưa lên Portal.
 * Không bịa endpoint, không dữ liệu giả; quyền do Backend kiểm tra.
 */
@Injectable({ providedIn: 'root' })
export class SystemApiService {
  private readonly http = inject(HttpClient);

  // ---- Java Backend: contract thật hiện có ----

  /** Danh mục hệ thống (CAT cấp hệ thống), Backend tự kiểm tra actor hệ thống. */
  searchSystemCategories(keyword: string, request: Partial<PageRequest>): Observable<unknown> {
    const page = normalizePageRequest({ sort: 'sortOrder,asc', ...request });
    const params = new HttpParams()
      .set('keyword', keyword)
      .set('page', page.page)
      .set('size', page.size)
      .set('sort', page.sort ?? 'sortOrder,asc');
    return this.http.get(`${environment.backendUrl}/api/v1/categories/system`, { params });
  }

  /** Danh mục permission, Backend yêu cầu ROLE_MANAGEMENT. */
  searchPermissions(keyword: string, request: Partial<PageRequest>): Observable<unknown> {
    const page = normalizePageRequest(request);
    const params = new HttpParams()
      .set('keyword', keyword)
      .set('page', page.page)
      .set('size', page.size);
    return this.http.get(`${environment.backendUrl}/api/v1/permissions`, { params });
  }

  /** Trang đầu danh mục hệ thống cho khu vực System Category. */
  listSystemCategories(): Observable<unknown> {
    return this.searchSystemCategories('', { page: 0, size: 20 });
  }

  /** Trang đầu danh mục permission cho khu vực System Roles. */
  listPermissions(): Observable<unknown> {
    return this.searchPermissions('', { page: 0, size: 20 });
  }

  // ---- System Unit of Measure Catalogue (CP-02, SYSTEM-owned) ----

  listSystemUnits(options?: {
    keyword?: string;
    unitGroup?: string;
    status?: string;
    page?: number;
    size?: number;
  }): Observable<unknown> {
    let params = new HttpParams()
      .set('page', String(options?.page ?? 0))
      .set('size', String(options?.size ?? 50));
    if (options?.keyword?.trim()) params = params.set('keyword', options.keyword.trim());
    if (options?.unitGroup?.trim()) params = params.set('unitGroup', options.unitGroup.trim());
    if (options?.status?.trim()) params = params.set('status', options.status.trim());
    return this.http.get(`${environment.backendUrl}/api/v1/system/units`, { params });
  }

  getSystemUnitDependencies(code: string): Observable<unknown> {
    return this.http.get(`${environment.backendUrl}/api/v1/system/units/${encodeURIComponent(code)}/dependencies`);
  }

  createSystemUnit(payload: Record<string, unknown>): Observable<unknown> {
    return this.http.post(`${environment.backendUrl}/api/v1/system/units`, payload);
  }

  updateSystemUnit(code: string, payload: Record<string, unknown>): Observable<unknown> {
    return this.http.put(`${environment.backendUrl}/api/v1/system/units/${encodeURIComponent(code)}`, payload);
  }

  changeSystemUnitStatus(code: string, status: 'ACTIVE' | 'INACTIVE', version: number): Observable<unknown> {
    return this.http.patch(`${environment.backendUrl}/api/v1/system/units/${encodeURIComponent(code)}/status`, {
      status,
      version,
    });
  }

  // ---- Machine Service: Contract v1, permission machine.* do service kiểm tra ----

  private machineGet(path: string): Observable<unknown> {
    if (!environment.machineServiceConfigured) {
      return throwError(() => new MachineServiceNotConfiguredError());
    }
    return this.http.get(`${environment.machineServiceUrl}/api/v1/${path}`);
  }

  listModels(): Observable<unknown> { return this.machineGet('models'); }
  listRuntimeInstances(): Observable<unknown> { return this.machineGet('runtime/instances'); }
  gpuQueueSummary(): Observable<unknown> { return this.machineGet('runtime/gpu/queues/summary'); }
  jobSummary(): Observable<unknown> { return this.machineGet('jobs/summary'); }
  listJobs(): Observable<unknown> { return this.machineGet('jobs'); }
  listDeadLetters(): Observable<unknown> { return this.machineGet('admin/jobs/dead-letters'); }
  aiPipelineObservability(): Observable<unknown> {
    return this.machineGet('admin/observability/ai-pipeline');
  }

  /** Availability thân thiện do Machine Service sở hữu (DEC-16.1). */
  aiAvailability(): Observable<unknown> { return this.machineGet('runtime/availability'); }
  /** Chi tiết worker cho System: GPU/CPU/VRAM, heartbeat, desired state. */
  listWorkers(): Observable<unknown> { return this.machineGet('runtime/workers'); }
  listRules(): Observable<unknown> { return this.machineGet('rules'); }
  listLegalDocuments(): Observable<unknown> { return this.machineGet('legal-documents'); }
  listEvaluations(): Observable<unknown> { return this.machineGet('evaluations'); }
  listFineTuneRuns(): Observable<unknown> { return this.machineGet('fine-tune-runs'); }
  listQuantizationRuns(): Observable<unknown> { return this.machineGet('quantization-runs'); }
  listDataPolicies(): Observable<unknown> { return this.machineGet('data-policies'); }

  private machinePost(path: string): Observable<unknown> {
    if (!environment.machineServiceConfigured) {
      return throwError(() => new MachineServiceNotConfiguredError());
    }
    return this.http.post(`${environment.machineServiceUrl}/api/v1/${path}`, {});
  }

  /** Lệnh job thật: Backend/Machine revalidate quyền machine.job.manage. */
  cancelJob(jobId: string): Observable<unknown> {
    return this.machinePost(`jobs/${encodeURIComponent(jobId)}/cancel`);
  }
  retryJob(jobId: string): Observable<unknown> {
    return this.machinePost(`jobs/${encodeURIComponent(jobId)}/retry`);
  }
  replayDeadLetter(jobId: string): Observable<unknown> {
    return this.machinePost(`admin/jobs/${encodeURIComponent(jobId)}/replay`);
  }
  /** Hủy AI request đang xếp hàng/chạy; không hủy được request đã hoàn thành. */
  cancelAiRequest(requestId: string): Observable<unknown> {
    return this.machinePost(`ai/requests/${encodeURIComponent(requestId)}/cancel`);
  }
}
