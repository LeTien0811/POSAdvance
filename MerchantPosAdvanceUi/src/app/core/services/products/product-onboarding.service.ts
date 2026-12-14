import { inject, Injectable, signal } from '@angular/core';
import { HttpHeaders, HttpParams } from '@angular/common/http';
import { Observable, of } from 'rxjs';
import { catchError, map, tap } from 'rxjs/operators';
import { ApiService } from '../systems/api.service';
import { NGXLogger } from '../systems/logger.service';
import {
  AdoptTemplatesRequest,
  AdoptTemplatesResponse,
  OnboardingStatusResponse,
  TemplateWithPriceResponse,
} from '../../models/product-onboarding.model';
import { PrimeTableAdapter } from '../../../shared/utils/prime-table.adapter';

@Injectable({
  providedIn: 'root',
})
export class ProductOnboardingService {
  private readonly apiService = inject(ApiService);
  private readonly logger = inject(NGXLogger);

  /**
   * Backend SSOT chưa triển khai nhóm endpoint /api/v1/catalog/product-onboarding/*.
   * UI phải giữ trạng thái trung thực, không tự gọi API 404 lúc tải trang hoặc trả dữ liệu giả;
   * quy trình tạo sản phẩm chuẩn đi qua GET /api/v1/pricing-management/prices và POST /api/v1/products.
   */
  public readonly isBackendImplemented = signal<boolean>(false);

  private readonly _status = signal<OnboardingStatusResponse | null>(null);
  private readonly _templates = signal<TemplateWithPriceResponse[]>([]);
  private readonly _isLoading = signal<boolean>(false);
  private readonly _isSubmitting = signal<boolean>(false);
  private readonly _totalTemplates = signal<number>(0);

  public readonly status = this._status.asReadonly();
  public readonly templates = this._templates.asReadonly();
  public readonly isLoading = this._isLoading.asReadonly();
  public readonly isSubmitting = this._isSubmitting.asReadonly();
  public readonly totalTemplates = this._totalTemplates.asReadonly();

  public getStatus(): Observable<OnboardingStatusResponse | null> {
    this._isLoading.set(true);
    return this.apiService.get<any>('/api/v1/catalog/product-onboarding/status').pipe(
      map((res) => (res && typeof res === 'object' && 'data' in res ? res.data : res)),
      tap({
        next: (data: OnboardingStatusResponse) => {
          this._status.set(data);
          this._isLoading.set(false);
        },
        error: (err) => {
          this.logger.error('Lỗi khi lấy trạng thái onboarding:', err);
          this._isLoading.set(false);
        },
      }),
      catchError((err) => {
        this.logger.error('ApiService lỗi getStatus onboarding:', err);
        this._isLoading.set(false);
        return of(null);
      }),
    );
  }

  public skipOnboarding(): Observable<OnboardingStatusResponse | null> {
    this._isLoading.set(true);
    return this.apiService.post<any>('/api/v1/catalog/product-onboarding/skip', {}).pipe(
      map((res) => (res && typeof res === 'object' && 'data' in res ? res.data : res)),
      tap({
        next: (data: OnboardingStatusResponse) => {
          this._status.set(data);
          this._isLoading.set(false);
        },
        error: (err) => {
          this.logger.error('Lỗi khi bỏ qua onboarding:', err);
          this._isLoading.set(false);
        },
      }),
      catchError((err) => {
        this.logger.error('ApiService lỗi skipOnboarding:', err);
        this._isLoading.set(false);
        return of(null);
      }),
    );
  }

  public fetchSuggestedTemplates(
    keyword?: string,
    categoryId?: string,
    page = 0,
    size = 10,
  ): Observable<TemplateWithPriceResponse[]> {
    this._isLoading.set(true);
    let params = new HttpParams()
      .set('page', page.toString())
      .set('size', size.toString());

    if (keyword && keyword.trim()) {
      params = params.set('keyword', keyword.trim());
    }
    if (categoryId && categoryId.trim()) {
      params = params.set('categoryId', categoryId.trim());
    }

    return this.apiService.get<any>('/api/v1/catalog/product-onboarding/templates', params).pipe(
      map((res) => {
        const pageData = res && typeof res === 'object' && 'data' in res ? res.data : res;
        if (pageData && typeof pageData === 'object' && 'totalElements' in pageData) {
          this._totalTemplates.set(pageData.totalElements || 0);
        }
        return PrimeTableAdapter.extractArray<TemplateWithPriceResponse>(res);
      }),
      tap({
        next: (items) => {
          this._templates.set(items);
          this._isLoading.set(false);
        },
        error: (err) => {
          this.logger.error('Lỗi khi tải mẫu sản phẩm gợi ý:', err);
          this._templates.set([]);
          this._isLoading.set(false);
        },
      }),
      catchError((err) => {
        this.logger.error('ApiService lỗi fetchSuggestedTemplates:', err);
        this._templates.set([]);
        this._isLoading.set(false);
        return of([]);
      }),
    );
  }

  public adoptTemplates(
    request: AdoptTemplatesRequest,
    idempotencyKey?: string,
  ): Observable<AdoptTemplatesResponse> {
    this._isSubmitting.set(true);

    let headers: HttpHeaders | undefined;
    if (idempotencyKey) {
      headers = new HttpHeaders({ 'Idempotency-Key': idempotencyKey });
    }

    return this.apiService
      .post<any>('/api/v1/catalog/product-onboarding/adopt-templates', request, headers)
      .pipe(
        map((res) => (res && typeof res === 'object' && 'data' in res ? res.data : res)),
        tap({
          next: (res: AdoptTemplatesResponse) => {
            this._isSubmitting.set(false);
            if (this._status()) {
              this._status.update((curr) =>
                curr
                  ? {
                      ...curr,
                      onboardingStatus: res.onboardingStatus,
                      experienceType: res.experienceType,
                      adoptedTemplateCount: curr.adoptedTemplateCount + res.createdCount,
                      totalProductCount: curr.totalProductCount + res.createdCount,
                    }
                  : null,
              );
            }
          },
          error: (err) => {
            this.logger.error('Lỗi khi adoptTemplates:', err);
            this._isSubmitting.set(false);
          },
        }),
      );
  }
}

