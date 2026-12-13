import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  EventEmitter,
  Input,
  OnInit,
  Output,
  inject,
  signal,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule, ReactiveFormsModule, FormBuilder, FormGroup, Validators } from '@angular/forms';
import { DialogModule } from 'primeng/dialog';
import { ButtonModule } from 'primeng/button';
import { SkeletonModule } from 'primeng/skeleton';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs/operators';
import { PolicyService } from '../../../../../../core/services/policies/policy.service';
import {
  RuleTypeSummaryResponse,
  ParameterSchemaResponse,
  CreatePolicyCommandRequest,
  PolicyKind,
  ParameterDraftInput,
} from '../../../../../../core/models/policy.model';
import { NotificationService } from '../../../../../../core/notifications/notification.service';

@Component({
  selector: 'app-policy-create-modal',
  standalone: true,
  imports: [CommonModule, FormsModule, ReactiveFormsModule, DialogModule, ButtonModule, SkeletonModule],
  templateUrl: './policy-create-modal.component.html',
  styleUrls: ['./policy-create-modal.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PolicyCreateModalComponent implements OnInit {
  @Input() visible = false;
  @Output() visibleChange = new EventEmitter<boolean>();
  @Output() policyCreated = new EventEmitter<void>();

  private readonly policyService = inject(PolicyService);
  private readonly fb = inject(FormBuilder);
  private readonly destroyRef = inject(DestroyRef);
  private readonly notification = inject(NotificationService);

  readonly ruleTypes = signal<RuleTypeSummaryResponse[]>([]);
  readonly selectedSchema = signal<ParameterSchemaResponse | null>(null);
  readonly isLoadingRules = signal<boolean>(false);
  readonly isLoadingSchema = signal<boolean>(false);
  readonly isSubmitting = signal<boolean>(false);
  readonly errorMessage = signal<string | null>(null);

  readonly form: FormGroup = this.fb.group({
    ruleTypeCode: ['', Validators.required],
    policyCode: ['', [Validators.required, Validators.pattern(/^[A-Z0-9_-]+$/)]],
    description: ['', [Validators.required, Validators.maxLength(255)]],
    policyKind: ['BASE' as PolicyKind, Validators.required],
    mergeStrategy: ['MERCHANT_OVERRIDE_SYSTEM'],
    mandatory: [false],
    sourceReference: [''],
    effectiveFrom: [''],
    effectiveTo: [''],
  });

  // Dynamic parameter values map: key -> input value
  readonly parameterValues = signal<Record<string, ParameterDraftInput>>({});

  ngOnInit(): void {
    this.loadRuleTypes();
  }

  loadRuleTypes(): void {
    this.isLoadingRules.set(true);
    this.policyService
      .getSupportedRuleTypes()
      .pipe(
        finalize(() => this.isLoadingRules.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (rules) => this.ruleTypes.set(rules),
        error: () => this.errorMessage.set('Không thể tải danh mục loại quy tắc. Vui lòng thử lại.'),
      });
  }

  onRuleTypeChange(code: string): void {
    if (!code) {
      this.selectedSchema.set(null);
      this.parameterValues.set({});
      return;
    }

    const selectedRule = this.ruleTypes().find((r) => r.ruleTypeCode === code);
    if (selectedRule) {
      this.form.patchValue({
        policyKind: selectedRule.defaultPolicyKind || 'BASE',
        mergeStrategy: selectedRule.defaultMergeStrategy || 'MERCHANT_OVERRIDE_SYSTEM',
      });
    }

    this.isLoadingSchema.set(true);
    this.errorMessage.set(null);
    this.policyService
      .getParameterSchema(code)
      .pipe(
        finalize(() => this.isLoadingSchema.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (schema) => {
          this.selectedSchema.set(schema);
          const initialParams: Record<string, ParameterDraftInput> = {};
          for (const param of schema.parameters) {
            initialParams[param.key] = {
              parameterKey: param.key,
              valueDecimal: param.defaultValue?.valueDecimal ?? (param.type === 'DECIMAL' ? 0 : null),
              valueBoolean: param.defaultValue?.valueBoolean ?? (param.type === 'BOOLEAN' ? false : null),
              valueText: param.defaultValue?.valueText ?? '',
              valueUnit: param.unit ?? '',
            };
          }
          this.parameterValues.set(initialParams);
        },
        error: () => this.errorMessage.set('Không thể tải cấu trúc tham số của loại quy tắc.'),
      });
  }

  updateParamDecimal(key: string, value: string): void {
    const num = value !== '' ? Number(value) : null;
    this.parameterValues.update((current) => ({
      ...current,
      [key]: { ...current[key], parameterKey: key, valueDecimal: num },
    }));
  }

  updateParamBoolean(key: string, value: boolean): void {
    this.parameterValues.update((current) => ({
      ...current,
      [key]: { ...current[key], parameterKey: key, valueBoolean: value },
    }));
  }

  updateParamText(key: string, value: string): void {
    this.parameterValues.update((current) => ({
      ...current,
      [key]: { ...current[key], parameterKey: key, valueText: value },
    }));
  }

  close(): void {
    this.visibleChange.emit(false);
  }

  submit(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }

    this.isSubmitting.set(true);
    this.errorMessage.set(null);

    const fv = this.form.value;
    const parametersList = Object.values(this.parameterValues());

    const request: CreatePolicyCommandRequest = {
      policyCode: fv.policyCode.trim().toUpperCase(),
      ruleTypeCode: fv.ruleTypeCode,
      policyKind: fv.policyKind,
      description: fv.description.trim(),
      mandatory: fv.mandatory,
      mergeStrategy: fv.mergeStrategy,
      sourceReference: fv.sourceReference ? fv.sourceReference.trim() : undefined,
      parameters: parametersList,
      effectiveFrom: fv.effectiveFrom ? new Date(fv.effectiveFrom).toISOString() : undefined,
      effectiveTo: fv.effectiveTo ? new Date(fv.effectiveTo).toISOString() : undefined,
    };

    this.policyService
      .createPolicy(request)
      .pipe(
        finalize(() => this.isSubmitting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (res) => {
          this.notification.success(`Đã khởi tạo chính sách ${res.policyCode} thành công.`);
          this.policyCreated.emit();
          this.close();
        },
        error: (err) => {
          const detail = err?.error?.message || 'Không thể tạo chính sách. Vui lòng kiểm tra tham số.';
          this.errorMessage.set(detail);
        },
      });
  }
}
