import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  OnInit,
  computed,
  inject,
  signal,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterModule, Router } from '@angular/router';
import { TableLazyLoadEvent, TableModule } from 'primeng/table';
import { ButtonModule } from 'primeng/button';
import { TagModule } from 'primeng/tag';
import { SkeletonModule } from 'primeng/skeleton';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs/operators';
import { NgIcon } from '@ng-icons/core';
import { HasPermissionDirective } from '../../../../../../core/authorization/has-permission.directive';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS, ACTION_POLICIES } from '../../../../../../core/authorization/permissions';
import { PolicyService } from '../../../../../../core/services/policies/policy.service';
import {
  PolicyDefinition,
  PolicyKind,
  PolicyLifecycleStatus,
  PolicyOwnerScope,
  PolicySearchParams,
} from '../../../../../../core/models/policy.model';
import { SearchBarComponent } from '../../../../../../shared/components/search-bar/search-bar.component';
import { PolicyCreateModalComponent } from '../../components/policy-create-modal/policy-create-modal.component';

@Component({
  selector: 'app-policy-list-page',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    RouterModule,
    TableModule,
    ButtonModule,
    TagModule,
    SkeletonModule,
    NgIcon,
    HasPermissionDirective,
    SearchBarComponent,
    PolicyCreateModalComponent,
  ],
  templateUrl: './policy-list.page.html',
  styleUrls: ['./policy-list.page.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PolicyListPage implements OnInit {
  readonly authorization = inject(AuthorizationFacade);
  get permissions() {
    return PERMISSIONS;
  }
  get actions() {
    return ACTION_POLICIES;
  }

  private readonly policyService = inject(PolicyService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  // Data signals
  readonly policies = signal<PolicyDefinition[]>([]);
  readonly totalRecords = signal<number>(0);
  readonly pageSize = signal<number>(10);
  readonly currentPage = signal<number>(0);
  readonly isLoading = signal<boolean>(false);
  readonly errorMessage = signal<string | null>(null);

  // Filters
  readonly searchQuery = signal<string>('');
  readonly selectedKind = signal<string>('ALL');
  readonly selectedScope = signal<string>('ALL');
  readonly selectedStatus = signal<string>('ALL');

  // Modal
  readonly showCreateModal = signal<boolean>(false);

  // Computed summary metrics for data-first strip
  readonly totalBase = computed(
    () => this.policies().filter((p) => p.policyKind === 'BASE').length,
  );
  readonly totalOverride = computed(
    () => this.policies().filter((p) => p.policyKind === 'OVERRIDE').length,
  );
  readonly totalMandatory = computed(
    () => this.policies().filter((p) => p.mandatory).length,
  );

  ngOnInit(): void {
    this.loadPolicies();
  }

  onLazyLoad(event: TableLazyLoadEvent): void {
    const page = event.first !== undefined && event.rows ? Math.floor(event.first / event.rows) : 0;
    const size = event.rows ?? 10;
    this.currentPage.set(page);
    this.pageSize.set(size);
    this.loadPolicies();
  }

  loadPolicies(): void {
    this.isLoading.set(true);
    this.errorMessage.set(null);

    const params: PolicySearchParams = {
      page: this.currentPage(),
      size: this.pageSize(),
      policyCode: this.searchQuery().trim() || undefined,
      policyKind: this.selectedKind() !== 'ALL' ? (this.selectedKind() as PolicyKind) : undefined,
      ownerScope: this.selectedScope() !== 'ALL' ? (this.selectedScope() as PolicyOwnerScope) : undefined,
      lifecycleStatus: this.selectedStatus() !== 'ALL' ? (this.selectedStatus() as PolicyLifecycleStatus) : undefined,
      sort: 'createdAt',
      direction: 'DESC',
    };

    this.policyService
      .searchCatalog(params)
      .pipe(
        finalize(() => this.isLoading.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (result) => {
          this.policies.set(result.items);
          this.totalRecords.set(result.totalElements);
        },
        error: () => {
          this.errorMessage.set('Không thể tải danh sách chính sách vận hành. Vui lòng thử lại.');
        },
      });
  }

  onSearch(query: string): void {
    this.searchQuery.set(query);
    this.currentPage.set(0);
    this.loadPolicies();
  }

  onKindFilterChange(kind: string): void {
    this.selectedKind.set(kind);
    this.currentPage.set(0);
    this.loadPolicies();
  }

  onScopeFilterChange(scope: string): void {
    this.selectedScope.set(scope);
    this.currentPage.set(0);
    this.loadPolicies();
  }

  onStatusFilterChange(status: string): void {
    this.selectedStatus.set(status);
    this.currentPage.set(0);
    this.loadPolicies();
  }

  openCreateModal(): void {
    this.showCreateModal.set(true);
  }

  viewDetail(policy: PolicyDefinition): void {
    const versionId = policy.effectiveVersion?.versionId;
    if (versionId) {
      this.router.navigate(['/dashboard/policies', policy.policyId], {
        queryParams: { versionId },
      });
    } else {
      this.router.navigate(['/dashboard/policies', policy.policyId]);
    }
  }

  getKindSeverity(kind: PolicyKind): 'success' | 'info' | 'warn' | 'danger' | 'secondary' {
    switch (kind) {
      case 'BASE':
        return 'info';
      case 'OVERRIDE':
        return 'warn';
      case 'EXTEND':
        return 'success';
      case 'EXCEPTION':
        return 'danger';
      default:
        return 'secondary';
    }
  }

  getStatusSeverity(status?: string): 'success' | 'info' | 'warn' | 'danger' | 'secondary' {
    switch (status) {
      case 'PUBLISHED':
        return 'success';
      case 'APPROVED':
        return 'info';
      case 'PENDING_APPROVAL':
        return 'warn';
      case 'REJECTED':
      case 'ARCHIVED':
        return 'danger';
      default:
        return 'secondary';
    }
  }
}
