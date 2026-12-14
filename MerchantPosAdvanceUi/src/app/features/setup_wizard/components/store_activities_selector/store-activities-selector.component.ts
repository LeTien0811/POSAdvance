import { Component, inject, computed } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ChipModule } from 'primeng/chip';
import { PaginatorModule } from 'primeng/paginator';
import { NgIcon } from '@ng-icons/core';
import { SetupWizardStateService } from '../../../../core/services/merchants/setup-wizard-state.service';
import { BusinessActivity } from '../../../../shared/interfaces/business-activities.interface';

@Component({
  selector: 'app-store-activities-selector',
  templateUrl: './store-activities-selector.component.html',
  standalone: true,
  imports: [CommonModule, ChipModule, PaginatorModule, NgIcon],
})
export class StoreActivitiesSelectorComponent {
  public wizardState = inject(SetupWizardStateService);

  activities = computed(() => this.wizardState.merchantSelectedActivities());

  toggleSelection(activity: BusinessActivity) {
    this.wizardState.clearError('storeBusinessActivities');
    const selectedIds = new Set(this.wizardState.storeActivityIds());

    if (selectedIds.has(activity.activitiesId)) {
      selectedIds.delete(activity.activitiesId);

      if (this.wizardState.storePrimaryActivityId() === activity.activitiesId) {
        const nextPrimary = selectedIds.values().next().value ?? null;
        this.wizardState.storePrimaryActivityId.set(nextPrimary);
      }
    } else {
      selectedIds.add(activity.activitiesId);
      if (!this.wizardState.storePrimaryActivityId()) {
        this.wizardState.storePrimaryActivityId.set(activity.activitiesId);
      }
    }
    this.wizardState.storeActivityIds.set(selectedIds);
  }

  togglePrimary(activityId: string, event: Event) {
    event.stopPropagation();
    this.wizardState.clearError('storeBusinessActivities');
    if (!this.wizardState.storeActivityIds().has(activityId)) return;

    if (this.wizardState.storePrimaryActivityId() === activityId) {
      this.wizardState.storePrimaryActivityId.set(null);
    } else {
      this.wizardState.storePrimaryActivityId.set(activityId);
    }
  }
}
