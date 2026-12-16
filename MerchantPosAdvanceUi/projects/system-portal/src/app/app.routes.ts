import { Routes } from '@angular/router';
import { systemAuthGuard } from './core/system-auth.guard';
import { AccessStateData, SystemAccessStateComponent } from './features/access-state.component';
import {
  SystemFieldDefinition,
  SystemSectionData,
  SystemSectionPageComponent,
} from './features/section-page.component';
import { SystemLayoutComponent } from './layout/system-layout.component';
import { SystemUnitsPageComponent } from './features/system-units.page';

/** Helper khai báo route khu vực, đặt trên bảng route chính. */
function section(path: string, data: SystemSectionData): Routes[number] {
  return { path, component: SystemSectionPageComponent, data };
}

/** Helper khai báo trang trạng thái truy cập ngoài layout quản trị. */
function accessState(path: string, data: AccessStateData): Routes[number] {
  return { path, component: SystemAccessStateComponent, data };
}

/** Whitelist trường theo DTO contract thật của từng loader. */
const JOB_SUMMARY_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'queued', label: 'Đang chờ' },
  { key: 'running', label: 'Đang chạy' },
  { key: 'failed', label: 'Thất bại' },
  { key: 'completed', label: 'Hoàn thành' },
  { key: 'asOf', label: 'Thời điểm' },
];
const OBSERVABILITY_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'failedJobs', label: 'Job thất bại' },
  { key: 'queuedJobs', label: 'Job đang chờ' },
  { key: 'outboxLag', label: 'Outbox lag' },
  { key: 'consumerLag', label: 'Consumer lag' },
  { key: 'gpuQueueDepth', label: 'Độ sâu hàng đợi GPU' },
  { key: 'p95LatencyMs', label: 'p95 latency (ms)' },
  { key: 'asOf', label: 'Thời điểm' },
];
const PERMISSION_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'code', label: 'Mã permission' },
  { key: 'resource', label: 'Tài nguyên' },
  { key: 'action', label: 'Hành động' },
  { key: 'permissionScope', label: 'Phạm vi' },
  { key: 'description', label: 'Mô tả' },
  { key: 'status', label: 'Trạng thái' },
];
const SYSTEM_CATEGORY_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'code', label: 'Mã' },
  { key: 'name', label: 'Tên' },
  { key: 'activityCode', label: 'Ngành' },
  { key: 'status', label: 'Trạng thái' },
  { key: 'sortOrder', label: 'Thứ tự' },
  { key: 'initialCategory', label: 'Danh mục khởi tạo' },
];
const MODEL_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'family', label: 'Dòng model' },
  { key: 'status', label: 'Vòng đời' },
  { key: 'quantization', label: 'Quantization' },
  { key: 'modelArtifactId', label: 'Mã artifact' },
];
const RUNTIME_INSTANCE_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'state', label: 'Trạng thái' },
  { key: 'gpuDeviceKey', label: 'GPU' },
  { key: 'peakVramMb', label: 'VRAM đỉnh (MB)' },
  { key: 'lastHeartbeatAt', label: 'Heartbeat cuối' },
  { key: 'instanceId', label: 'Mã instance' },
];
const GPU_QUEUE_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'activeLeases', label: 'GPU lease đang hoạt động' },
  { key: 'asOf', label: 'Thời điểm' },
];
const JOB_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'jobType', label: 'Loại job' },
  { key: 'status', label: 'Trạng thái' },
  { key: 'ownerModule', label: 'Module sở hữu' },
  { key: 'attemptNo', label: 'Lần thử' },
  { key: 'progressPercent', label: 'Tiến độ (%)' },
  { key: 'errorCode', label: 'Mã lỗi' },
  { key: 'updatedAt', label: 'Cập nhật cuối' },
];
const AVAILABILITY_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'label', label: 'Trạng thái AI' },
  { key: 'status', label: 'Mã trạng thái' },
  { key: 'lastHeartbeatAt', label: 'Heartbeat cuối' },
  { key: 'asOf', label: 'Thời điểm' },
];
const WORKER_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'label', label: 'Trạng thái' },
  { key: 'status', label: 'Mã' },
  { key: 'workerSubject', label: 'Worker' },
  { key: 'modelRevision', label: 'Model revision' },
  { key: 'cpuPercent', label: 'CPU %' },
  { key: 'gpuPercent', label: 'GPU %' },
  { key: 'vramUsedMb', label: 'VRAM dùng (MB)' },
  { key: 'lastHeartbeatAt', label: 'Heartbeat cuối' },
];
const RULE_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'ruleKey', label: 'Khóa' }, { key: 'name', label: 'Tên' },
  { key: 'ruleType', label: 'Loại' }, { key: 'scope', label: 'Phạm vi' },
  { key: 'latestRevisionNo', label: 'Revision' }, { key: 'latestStatus', label: 'Trạng thái' },
];
const LEGAL_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'title', label: 'Tiêu đề' }, { key: 'documentType', label: 'Loại' },
  { key: 'documentNumber', label: 'Số văn bản' },
  { key: 'issuingAuthority', label: 'Cơ quan ban hành' },
  { key: 'knowledgeKind', label: 'Loại tri thức' },
];
const RUN_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'status', label: 'Trạng thái' }, { key: 'createdAt', label: 'Tạo lúc' },
  { key: 'updatedAt', label: 'Cập nhật' },
];
const POLICY_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'policyKey', label: 'Khóa' }, { key: 'scopeType', label: 'Phạm vi' },
  { key: 'revisionNo', label: 'Revision' }, { key: 'status', label: 'Trạng thái' },
];
const DEAD_LETTER_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'topic', label: 'Topic' },
  { key: 'errorCode', label: 'Mã lỗi' },
  { key: 'eventId', label: 'Mã sự kiện' },
  { key: 'createdAt', label: 'Thời điểm' },
  { key: 'deadLetterId', label: 'Mã dead-letter' },
];

/**
 * Routing riêng của System Portal.
 * Panel có loader là contract GET thật (Java Backend hoặc Machine Service);
 * khu vực chưa có contract đọc hiển thị BLOCKED_BACKEND_ENDPOINT.
 * Guard kiểm tra bằng chứng System membership, Backend Authorization
 * vẫn là thẩm quyền cuối cho từng API.
 */
export const routes: Routes = [
  {
    path: '',
    component: SystemLayoutComponent,
    canActivate: [systemAuthGuard],
    children: [
      { path: '', redirectTo: 'dashboard', pathMatch: 'full' },
      section('dashboard', {
        title: 'Tổng quan hệ thống',
        description: 'Tổng hợp job và quan sát AI pipeline theo quyền được Backend cấp.',
        panels: [
          { title: 'Trạng thái AI (Machine Service)', loader: 'aiAvailability', fields: AVAILABILITY_FIELDS },
          { title: 'Tổng hợp job', loader: 'jobSummary', fields: JOB_SUMMARY_FIELDS },
          {
            title: 'Quan sát AI pipeline',
            loader: 'aiPipelineObservability',
            fields: OBSERVABILITY_FIELDS,
          },
        ],
      }),
      section('system-members', {
        title: 'System Member Management',
        description: 'Quản trị System Member theo Actor/Authorization contract của Backend.',
      }),
      section('system-roles', {
        title: 'System Roles & Permissions',
        description: 'Danh mục permission hệ thống; Backend yêu cầu ROLE_MANAGEMENT.',
        panels: [
          { title: 'Danh mục permission', loader: 'listPermissions', fields: PERMISSION_FIELDS },
        ],
      }),
      { path: 'system-units', component: SystemUnitsPageComponent },
      section('system-categories', {
        title: 'System Category & Configuration',
        description: 'Danh mục hệ thống theo Owner Decisions còn hiệu lực.',
        panels: [
          {
            title: 'Danh mục hệ thống',
            loader: 'listSystemCategories',
            fields: SYSTEM_CATEGORY_FIELDS,
          },
        ],
      }),
      section('system-audit', {
        title: 'System Audit',
        description: 'Nhật ký kiểm toán cấp hệ thống theo phạm vi được cấp quyền.',
      }),
      section('machine/rules', {
        title: 'AI Rule Governance',
        description: 'Quy tắc AI và duyệt bốn mắt theo contract v1.1.',
        panels: [{ title: 'Quy tắc AI', loader: 'listRules', fields: RULE_FIELDS }],
      }),
      section('machine/legal-knowledge', {
        title: 'Legal Knowledge, Review & Approval',
        description: 'Tri thức pháp lý KR-01/KR-02 theo contract v1.1.',
        panels: [{ title: 'Văn bản pháp lý', loader: 'listLegalDocuments', fields: LEGAL_FIELDS }],
      }),
      section('machine/models', {
        title: 'Model Lifecycle',
        description: 'Registry và vòng đời model, baseline BGE-M3/Qwen3-4B/Gemma 3 4B QAT.',
        panels: [{ title: 'Model artifact', loader: 'listModels', fields: MODEL_FIELDS }],
      }),
      section('machine/model-evaluation', {
        title: 'Model Evaluation',
        description: 'Đánh giá chất lượng model và RAG theo contract v1.1.',
        panels: [{ title: 'Lượt đánh giá', loader: 'listEvaluations', fields: RUN_FIELDS }],
      }),
      section('machine/fine-tuning', {
        title: 'Fine-tuning & Quantization',
        description: 'FineTuneRun và QuantizationRun theo contract v1.1.',
        panels: [
          { title: 'Fine-tuning', loader: 'listFineTuneRuns', fields: RUN_FIELDS },
          { title: 'Quantization', loader: 'listQuantizationRuns', fields: RUN_FIELDS },
        ],
      }),
      section('machine/runtime', {
        title: 'Inference Runtime CPU/GPU',
        description: 'Instance suy luận và hàng đợi GPU theo contract Machine Service.',
        panels: [
          { title: 'Trạng thái AI', loader: 'aiAvailability', fields: AVAILABILITY_FIELDS },
          { title: 'Worker local (chi tiết System)', loader: 'listWorkers', fields: WORKER_FIELDS },
          {
            title: 'Instance suy luận',
            loader: 'listRuntimeInstances',
            fields: RUNTIME_INSTANCE_FIELDS,
          },
          { title: 'Hàng đợi GPU', loader: 'gpuQueueSummary', fields: GPU_QUEUE_FIELDS },
        ],
      }),
      section('machine/jobs', {
        title: 'Job Management, Retry/Cancel/Resume/DLQ',
        description:
          'Danh sách job và dead-letter; retry/cancel/replay qua API lệnh, resume chờ contract riêng.',
        panels: [
          { title: 'Công việc nền', loader: 'listJobs', fields: JOB_FIELDS },
          { title: 'Dead-letter (DLQ)', loader: 'listDeadLetters', fields: DEAD_LETTER_FIELDS },
        ],
      }),
      section('machine/data-governance', {
        title: 'Data Governance, Retention & Legal Hold',
        description: 'Chính sách dữ liệu, lưu giữ và legal hold theo contract v1.1.',
        panels: [{ title: 'Chính sách dữ liệu', loader: 'listDataPolicies', fields: POLICY_FIELDS }],
      }),
      section('machine/membership-projection', {
        title: 'Membership Projection Reconciliation',
        description: 'Đối soát projection; projection không phải nguồn cấp quyền.',
      }),
    ],
  },
  accessState('login-required', {
    kind: 'empty',
    title: 'Đăng nhập System Portal',
    description:
      'Phiên làm việc chưa được xác thực (401). Vui lòng đăng nhập bằng tài khoản System hợp lệ qua cổng xác thực POS Advance.',
    code: 'UNAUTHENTICATED',
  }),
  accessState('forbidden', {
    kind: 'error',
    title: 'Không có quyền truy cập System Portal',
    description:
      'Tài khoản hiện tại không có bằng chứng System membership (exact realm System + Core SystemMembership ACTIVE) do Backend xác minh.',
    code: 'ACCESS_DENIED',
  }),
  accessState('blocked-authorization', {
    kind: 'blocked',
    title: 'Chưa xác minh được quyền hệ thống',
    description:
      'Backend chưa công bố catalogue View/Action hệ thống hoặc bằng chứng System membership đủ để mở layout quản trị.',
    code: 'BLOCKED_AUTHORIZATION_CATALOGUE',
  }),
  accessState('server-error', {
    kind: 'error',
    title: 'Lỗi hệ thống',
    description: 'Không xác minh được phiên đăng nhập với Backend.',
    code: 'SERVER_ERROR',
  }),
  { path: '**', redirectTo: '' },
];
