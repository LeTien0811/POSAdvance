import { Component, inject, OnInit, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ChipModule } from 'primeng/chip';
import { PaginatorModule } from 'primeng/paginator';
import { SkeletonModule } from 'primeng/skeleton';
import { NgIcon } from '@ng-icons/core';
import { BusinessActivitiesService } from '../../../../core/services/merchants/bussines-activitites.service';
import { SetupWizardStateService } from '../../../../core/services/merchants/setup-wizard-state.service';
import { BusinessActivity } from '../../../../shared/interfaces/business-activities.interface';

@Component({
  selector: 'app-merchant-activities-selector',
  templateUrl: './merchant-activities-selector.component.html',
  standalone: true,
  imports: [CommonModule, ChipModule, PaginatorModule, SkeletonModule, NgIcon]
})
export class MerchantActivitiesSelectorComponent implements OnInit {
  private activitiesService = inject(BusinessActivitiesService);
  public wizardState = inject(SetupWizardStateService);

  activities = signal<BusinessActivity[]>([]);
  totalRecords = signal<number>(0);
  first = signal<number>(0);
  rows = signal<number>(10);
  
  isLoading = signal<boolean>(true);
  isError = signal<boolean>(false);

  ngOnInit() {
    this.loadActivities();
  }

  loadActivities() {
    this.isLoading.set(true);
    this.isError.set(false);
    const page = Math.floor(this.first() / this.rows());
    
    this.activitiesService.getActivities(page, this.rows()).subscribe({
      next: (res) => {
        this.activities.set(res.content);
        this.totalRecords.set(res.totalElements);
        this.isLoading.set(false);
      },
      error: () => {
        this.isError.set(true);
        this.isLoading.set(false);
      }
    });
  }

  onPageChange(event: any) {
    this.first.set(event.first);
    this.rows.set(event.rows);
    this.loadActivities();
  }

  toggleSelection(activity: BusinessActivity) {
    this.wizardState.clearError('businessActivities');
    const selectedIds = new Set(this.wizardState.merchantActivityIds());
    const selectedList = [...this.wizardState.merchantSelectedActivities()];

    if (selectedIds.has(activity.activitiesId)) {
      selectedIds.delete(activity.activitiesId);
      this.wizardState.merchantSelectedActivities.set(selectedList.filter(a => a.activitiesId !== activity.activitiesId));
      
      if (this.wizardState.merchantPrimaryActivityId() === activity.activitiesId) {
        this.wizardState.merchantPrimaryActivityId.set(null);
      }
    } else {
      selectedIds.add(activity.activitiesId);
      this.wizardState.merchantSelectedActivities.set([...selectedList, activity]);
    }
    this.wizardState.merchantActivityIds.set(selectedIds);
  }

  togglePrimary(activityId: string, event: Event) {
    event.stopPropagation();
    this.wizardState.clearError('businessActivities');
    if (!this.wizardState.merchantActivityIds().has(activityId)) return; // Primary must be selected
    
    if (this.wizardState.merchantPrimaryActivityId() === activityId) {
      this.wizardState.merchantPrimaryActivityId.set(null);
    } else {
      this.wizardState.merchantPrimaryActivityId.set(activityId);
    }
  }
}
