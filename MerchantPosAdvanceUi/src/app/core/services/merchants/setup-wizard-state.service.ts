import { Injectable, signal } from '@angular/core';
import { BusinessActivity } from '../../../shared/interfaces/business-activities.interface';

@Injectable({
  providedIn: 'root'
})
export class SetupWizardStateService {
  public merchantActivityIds = signal<Set<string>>(new Set());
  public merchantPrimaryActivityId = signal<string | null>(null);
  
  public merchantSelectedActivities = signal<BusinessActivity[]>([]);

  public storeActivityIds = signal<Set<string>>(new Set());
  public storePrimaryActivityId = signal<string | null>(null);

  public validationErrors = signal<Record<string, string>>({});
  public currentStep = signal<number>(0);

  setErrors(errors: Record<string, string>): void {
    this.validationErrors.set(errors);
  }

  clearError(fieldName: string): void {
    const currentErrors = { ...this.validationErrors() };
    if (currentErrors[fieldName]) {
      delete currentErrors[fieldName];
      this.validationErrors.set(currentErrors);
    }
  }

  getError(fieldName: string): string | null {
    return this.validationErrors()[fieldName] || null;
  }
}
