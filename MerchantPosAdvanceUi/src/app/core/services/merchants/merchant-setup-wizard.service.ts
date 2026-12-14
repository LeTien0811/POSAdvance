import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  GroupSetupWizardRequest,
  GroupSetupWizardResponse,
} from '../../../shared/interfaces/setup_wizard_request.interface';

/**
 * Service gọi endpoint Group-first canonical duy nhất.
 * Không fallback sang endpoint legacy /api/v1/merchants/setup-wizard.
 */
@Injectable({ providedIn: 'root' })
export class MerchantSetupWizardService {
  private readonly http = inject(HttpClient);

  registerGroup(
    request: GroupSetupWizardRequest,
    idempotencyKey: string,
  ): Observable<GroupSetupWizardResponse> {
    const headers = new HttpHeaders({ 'Idempotency-Key': idempotencyKey });
    return this.http.post<GroupSetupWizardResponse>(
      '/api/v1/merchants/setup-wizard/group',
      request,
      { headers },
    );
  }
}
