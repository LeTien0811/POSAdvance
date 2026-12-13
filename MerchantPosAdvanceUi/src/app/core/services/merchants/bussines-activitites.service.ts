import { inject, Injectable } from '@angular/core';
import { ApiService } from '../systems/api.service';
import { Observable } from 'rxjs';
import { HttpParams } from '@angular/common/http';
import { BusinessActivity, PageResponse } from '../../../shared/interfaces/business-activities.interface';

@Injectable({
  providedIn: 'root',
})
export class BusinessActivitiesService {
  private readonly apiService = inject(ApiService);

  getActivities(page: number = 0, size: number = 50): Observable<PageResponse<BusinessActivity>> {
    const params = new HttpParams()
      .set('page', page.toString())
      .set('size', size.toString());

    return this.apiService.get<PageResponse<BusinessActivity>>(
      '/api/v1/business-activities',
      params,
    );
  }
}
