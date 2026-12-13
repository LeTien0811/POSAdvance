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
import { FormsModule, ReactiveFormsModule, FormBuilder, FormGroup, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterModule } from '@angular/router';
import { TableModule } from 'primeng/table';
import { ButtonModule } from 'primeng/button';
import { TagModule } from 'primeng/tag';
import { SkeletonModule } from 'primeng/skeleton';
import { DialogModule } from 'primeng/dialog';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs/operators';
import { HasPermissionDirective } from '../../../../../../core/authorization/has-permission.directive';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS, ACTION_POLICIES } from '../../../../../../core/authorization/permissions';
import { PolicyService } from '../../../../../../core/services/policies/policy.service';
import {
  PolicyCatalogDetail,
  PolicyVersion,
  PolicyAssignmentResponse,
  PolicyAuditEntryResponse,
  PolicyApprovalHistoryResponse,
  PolicyDistributionPreviewResponse,
  PolicyVersionProvenanceResponse,
  ParameterDraftInput,
  PolicySimulationRequest,
  PolicySimulationResponse,
  PolicyBindingMode,
  PolicyTargetScope,
} from '../../../../../../core/models/policy.model';
import { NotificationService } from '../../../../../../core/notifications/notification.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';

type DetailTab = 'parameters' | 'versions' | 'assignments' | 'audit' | 'simulation';

@Component({
  selector: 'app-policy-detail-page',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    ReactiveFormsModule,
    RouterModule,
    TableModule,
    ButtonModule,
    TagModule,
    SkeletonModule,
    DialogModule,
    HasPermissionDirective,
  ],
  templateUrl: './policy-detail.page.html',
  styleUrls: ['./policy-detail.page.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PolicyDetailPage implements OnInit {
  readonly authorization = inject(AuthorizationFacade);
  get permissions() {
    return PERMISSIONS;
  }
  get actions() {
    return ACTION_POLICIES;
  }

  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly policyService = inject(PolicyService);
  private readonly notification = inject(NotificationService);
  readonly storeContext = inject(StoreContextService);
  private readonly fb = inject(FormBuilder);
  private readonly destroyRef = inject(DestroyRef);

  // Policy & Version identification
  readonly policyId = signal<string>('');
  readonly currentVersionId = signal<string>('');

  // Main Detail Data
  readonly detail = signal<PolicyCatalogDetail | null>(null);
  readonly versions = signal<PolicyVersion[]>([]);
  readonly assignments = signal<PolicyAssignmentResponse[]>([]);
  readonly auditEntries = signal<PolicyAuditEntryResponse[]>([]);
  readonly approvalHistory = signal<PolicyApprovalHistoryResponse | null>(null);
  readonly provenance = signal<PolicyVersionProvenanceResponse | null>(null);

  // UI state
  readonly activeTab = signal<DetailTab>('parameters');
  readonly isLoading = signal<boolean>(true);
  readonly isActionLoading = signal<boolean>(false);
  readonly isPreviewing = signal<boolean>(false);
  readonly distributionPreview = signal<PolicyDistributionPreviewResponse | null>(null);
  readonly errorMessage = signal<string | null>(null);

  // Edit draft dialog state
  readonly showEditDraftModal = signal<boolean>(false);
  readonly draftParamValues = signal<Record<string, ParameterDraftInput>>({});
  readonly draftReason = signal<string>('');

  // Create Assignment dialog state
  readonly showAssignModal = signal<boolean>(false);
  readonly assignForm: FormGroup = this.fb.group({
    targetScope: ['STORE' as PolicyTargetScope, Validators.required],
    targetStoreId: [''],
    bindingMode: ['FOLLOW_PUBLISHED' as PolicyBindingMode, Validators.required],
    pinnedVersionId: [''],
    effectiveFrom: [''],
    effectiveTo: [''],
  });

  // Approval dialog state
  readonly showApprovalModal = signal<boolean>(false);
  readonly approvalDecision = signal<'APPROVED' | 'REJECTED'>('APPROVED');
  readonly approvalComment = signal<string>('');

  // Simulation state
  readonly simulationResult = signal<PolicySimulationResponse | null>(null);
  readonly isSimulating = signal<boolean>(false);
  readonly simStoreId = signal<string>('');

  // Computed properties
  readonly definition = computed(() => this.detail()?.definition);
  readonly version = computed(() => this.detail()?.version);
  readonly isDraft = computed(() => this.version()?.status === 'DRAFT');
  readonly isPendingApproval = computed(() => this.version()?.status === 'PENDING_APPROVAL');
  readonly isPublished = computed(() => this.version()?.status === 'PUBLISHED');

  ngOnInit(): void {
    this.route.paramMap.pipe(takeUntilDestroyed(this.destroyRef)).subscribe((params) => {
      const id = params.get('id');
      if (id) {
        this.policyId.set(id);
        const queryVersionId = this.route.snapshot.queryParamMap.get('versionId');
        if (queryVersionId) {
          this.currentVersionId.set(queryVersionId);
        }
        this.loadDetail();
      }
    });
  }

  loadDetail(): void {
    this.isLoading.set(true);
    this.errorMessage.set(null);

    const pid = this.policyId();
    const vid = this.currentVersionId();

    if (vid) {
      this.fetchDetailByVersion(pid, vid);
    } else {
      // First fetch versions list to pick the latest
      this.policyService
        .listVersions(pid)
        .pipe(
          finalize(() => this.isLoading.set(false)),
          takeUntilDestroyed(this.destroyRef),
        )
        .subscribe({
          next: (verList) => {
            this.versions.set(verList);
            if (verList.length > 0) {
              const latestVer = verList[0];
              this.currentVersionId.set(latestVer.versionId);
              this.fetchDetailByVersion(pid, latestVer.versionId);
            }
          },
          error: () => this.errorMessage.set('Không thể tải thông tin phiên bản chính sách.'),
        });
    }
  }

  private fetchDetailByVersion(pid: string, vid: string): void {
    this.policyService
      .getDetail(pid, vid)
      .pipe(
        finalize(() => this.isLoading.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (data) => {
          this.detail.set(data);
          this.currentVersionId.set(data.version.versionId);
          // Also load version list for history tab
          this.loadVersionsList();
          this.loadProvenance();
          if (this.activeTab() === 'assignments') this.loadAssignments();
          if (this.activeTab() === 'audit') this.loadAuditTrail();
        },
        error: () => this.errorMessage.set('Không thể tải chi tiết chính sách.'),
      });
  }

  switchTab(tab: DetailTab): void {
    this.activeTab.set(tab);
    if (tab === 'versions') this.loadVersionsList();
    if (tab === 'assignments') this.loadAssignments();
    if (tab === 'audit') {
      this.loadAuditTrail();
      this.loadApprovalHistory();
    }
  }

  selectVersion(ver: PolicyVersion): void {
    this.currentVersionId.set(ver.versionId);
    this.fetchDetailByVersion(this.policyId(), ver.versionId);
  }

  loadVersionsList(): void {
    this.policyService
      .listVersions(this.policyId())
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (list) => this.versions.set(list),
      });
  }

  loadAssignments(): void {
    this.policyService
      .listAssignments(this.policyId())
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (res) => this.assignments.set(res.items),
      });
  }

  loadAuditTrail(): void {
    this.policyService
      .getAuditTrail(this.policyId())
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (res) => this.auditEntries.set(res.items),
      });
  }

  loadApprovalHistory(): void {
    const vid = this.currentVersionId();
    if (!vid) return;
    this.policyService
      .getApprovalHistory(this.policyId(), vid)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (res) => this.approvalHistory.set(res),
      });
  }

  // Action: Submit for approval
  submitForApproval(): void {
    const ver = this.version();
    if (!ver) return;

    this.isActionLoading.set(true);
    this.policyService
      .submitForApproval(this.policyId(), ver.versionId, {})
      .pipe(
        finalize(() => this.isActionLoading.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: () => {
          this.notification.success('Đã gửi phiên bản đi phê duyệt thành công.');
          this.loadDetail();
        },
        error: (err) => {
          const msg = err?.error?.message || 'Không thể gửi phê duyệt.';
          this.notification.error(msg);
        },
      });
  }

  // Open Approval Dialog
  openApprovalModal(decision: 'APPROVED' | 'REJECTED'): void {
    this.approvalDecision.set(decision);
    this.approvalComment.set('');
    this.showApprovalModal.set(true);
  }

  // Execute Approval / Rejection
  executeApproval(): void {
    const ver = this.version();
    if (!ver) return;

    this.isActionLoading.set(true);
    const req = {
      decision: this.approvalDecision(),
      comment: this.approvalComment().trim(),
    };

    const call$ =
      this.approvalDecision() === 'APPROVED'
        ? this.policyService.approveVersion(this.policyId(), ver.versionId, req)
        : this.policyService.rejectVersion(this.policyId(), ver.versionId, req);

    call$
      .pipe(
        finalize(() => {
          this.isActionLoading.set(false);
          this.showApprovalModal.set(false);
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (res) => {
          const actionText = res.status === 'APPROVED' ? 'Phê duyệt' : 'Từ chối';
          this.notification.success(`Đã ${actionText} phiên bản thành công.`);
          this.loadDetail();
        },
        error: (err) => {
          const msg = err?.error?.message || 'Thao tác phê duyệt thất bại.';
          this.notification.error(msg);
        },
      });
  }

  // Action: Create draft from current published version
  createDraftFromCurrent(): void {
    const ver = this.version();
    if (!ver) return;

    this.isActionLoading.set(true);
    this.policyService
      .createDraftFromVersion(this.policyId(), {
        sourceVersionId: ver.versionId,
        reason: 'Khởi tạo bản nháp mới từ phiên bản v' + ver.versionNo,
      })
      .pipe(
        finalize(() => this.isActionLoading.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (res) => {
          this.notification.success(`Đã tạo bản nháp mới v${res.versionNo}.`);
          this.currentVersionId.set(res.versionId);
          this.loadDetail();
        },
        error: (err) => {
          const msg = err?.error?.message || 'Không thể tạo bản nháp mới.';
          this.notification.error(msg);
        },
      });
  }

  // Edit draft dialog
  openEditDraftModal(): void {
    const ver = this.version();
    if (!ver) return;

    const initialMap: Record<string, ParameterDraftInput> = {};
    for (const p of ver.parameters) {
      initialMap[p.key] = {
        parameterKey: p.key,
        valueDecimal: p.decimalValue,
        valueBoolean: p.booleanValue,
        valueText: p.textValue,
        valueUnit: p.unit ?? undefined,
      };
    }
    this.draftParamValues.set(initialMap);
    this.draftReason.set('');
    this.showEditDraftModal.set(true);
  }

  updateDraftDecimal(key: string, val: string): void {
    const num = val !== '' ? Number(val) : null;
    this.draftParamValues.update((curr) => ({
      ...curr,
      [key]: { ...curr[key], parameterKey: key, valueDecimal: num },
    }));
  }

  updateDraftBoolean(key: string, val: boolean): void {
    this.draftParamValues.update((curr) => ({
      ...curr,
      [key]: { ...curr[key], parameterKey: key, valueBoolean: val },
    }));
  }

  updateDraftText(key: string, val: string): void {
    this.draftParamValues.update((curr) => ({
      ...curr,
      [key]: { ...curr[key], parameterKey: key, valueText: val },
    }));
  }

  saveDraft(): void {
    const ver = this.version();
    if (!ver) return;

    this.isActionLoading.set(true);
    const paramsList = Object.values(this.draftParamValues());

    this.policyService
      .updateDraft(this.policyId(), ver.versionId, {
        expectedRevision: ver.revision,
        reason: this.draftReason().trim() || undefined,
        parameters: paramsList,
      })
      .pipe(
        finalize(() => {
          this.isActionLoading.set(false);
          this.showEditDraftModal.set(false);
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: () => {
          this.notification.success('Đã cập nhật bản nháp thành công.');
          this.loadDetail();
        },
        error: (err) => {
          const msg = err?.error?.message || 'Cập nhật bản nháp thất bại.';
          this.notification.error(msg);
        },
      });
  }

  // Assignment actions
  openAssignModal(): void {
    this.assignForm.reset({
      targetScope: 'STORE',
      targetStoreId: '',
      bindingMode: 'FOLLOW_PUBLISHED',
      pinnedVersionId: '',
      effectiveFrom: '',
      effectiveTo: '',
    });
    this.showAssignModal.set(true);
  }

  submitAssignment(): void {
    if (this.assignForm.invalid) return;

    this.isActionLoading.set(true);
    const fv = this.assignForm.value;

    this.policyService
      .createAssignment(this.policyId(), {
        targetScope: fv.targetScope,
        targetStoreId: fv.targetScope === 'STORE' ? fv.targetStoreId || null : null,
        bindingMode: fv.bindingMode,
        pinnedVersionId: fv.bindingMode === 'PINNED_VERSION' ? fv.pinnedVersionId || null : null,
        effectiveFrom: fv.effectiveFrom ? new Date(fv.effectiveFrom).toISOString() : undefined,
        effectiveTo: fv.effectiveTo ? new Date(fv.effectiveTo).toISOString() : undefined,
      })
      .pipe(
        finalize(() => {
          this.isActionLoading.set(false);
          this.showAssignModal.set(false);
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: () => {
          this.notification.success('Đã phân phối chính sách thành công.');
          this.loadAssignments();
        },
        error: (err) => {
          const msg = err?.error?.message || 'Phân phối chính sách thất bại.';
          this.notification.error(msg);
        },
      });
  }

  toggleAssignmentStatus(assignment: PolicyAssignmentResponse): void {
    this.isActionLoading.set(true);
    const call$ =
      assignment.status === 'ENABLED'
        ? this.policyService.disableAssignment(assignment.assignmentId, 'Tạm dừng phân phối từ giao diện')
        : this.policyService.enableAssignment(assignment.assignmentId, 'Kích hoạt lại phân phối');

    call$
      .pipe(
        finalize(() => this.isActionLoading.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: () => {
          this.notification.success('Đã cập nhật trạng thái phân phối.');
          this.loadAssignments();
        },
        error: () => this.notification.error('Cập nhật trạng thái phân phối thất bại.'),
      });
  }

  loadProvenance(): void {
    const vid = this.currentVersionId();
    if (!vid) return;
    this.policyService
      .getProvenance(this.policyId(), vid)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (res) => this.provenance.set(res),
      });
  }

  runDistributionPreview(): void {
    if (this.assignForm.invalid) return;
    this.isPreviewing.set(true);
    this.distributionPreview.set(null);
    const fv = this.assignForm.value;
    const req = {
      targetScope: fv.targetScope,
      targetStoreId: fv.targetScope === 'STORE' ? fv.targetStoreId || null : null,
      bindingMode: fv.bindingMode,
      pinnedVersionId: fv.bindingMode === 'PINNED_VERSION' ? fv.pinnedVersionId || null : null,
      effectiveFrom: fv.effectiveFrom ? new Date(fv.effectiveFrom).toISOString() : undefined,
      effectiveTo: fv.effectiveTo ? new Date(fv.effectiveTo).toISOString() : undefined,
    };
    this.policyService
      .previewDistribution(this.policyId(), req)
      .pipe(
        finalize(() => this.isPreviewing.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (res) => this.distributionPreview.set(res),
        error: (err) => {
          const msg = err?.error?.message || 'Không thể xem trước tác động phân phối.';
          this.notification.error(msg);
        },
      });
  }

  // Dry-run simulation
  runSimulation(): void {
    const def = this.definition();
    if (!def) return;

    this.isSimulating.set(true);
    this.simulationResult.set(null);

    const req: PolicySimulationRequest = {
      ruleTypeCode: def.ruleTypeCode,
      storeId: this.simStoreId() || undefined,
      effectiveAt: new Date().toISOString(),
    };

    this.policyService
      .dryRunSimulation(req)
      .pipe(
        finalize(() => this.isSimulating.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (res) => this.simulationResult.set(res),
        error: (err) => {
          const msg = err?.error?.message || 'Chạy mô phỏng thất bại.';
          this.notification.error(msg);
        },
      });
  }

  backToList(): void {
    this.router.navigate(['/dashboard/policies']);
  }
}
