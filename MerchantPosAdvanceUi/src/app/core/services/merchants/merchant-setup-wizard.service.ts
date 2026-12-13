import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { SetupWizardRequest } from '../../../shared/interfaces/setup_wizard_request.interface';

@Injectable({ providedIn: 'root' })
export class MerchantSetupWizardService {
  private readonly http = inject(HttpClient);

  fetch(request: SetupWizardRequest) {
    return this.http.post<{ message: string }>('/api/v1/merchants/setup-wizard', request);
  }
}
