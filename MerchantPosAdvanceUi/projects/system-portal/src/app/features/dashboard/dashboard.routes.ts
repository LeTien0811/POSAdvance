import { Routes } from '@angular/router';
import { SystemFieldDefinition } from '../../shared/section-page.component';
import { section } from '../../shared/section-route';

/** Route của feature, tách khỏi app.routes.ts để sửa độc lập. */
const AVAILABILITY_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'label', label: 'Trạng thái AI' },
  { key: 'status', label: 'Mã trạng thái' },
  { key: 'lastHeartbeatAt', label: 'Heartbeat cuối' },
  { key: 'asOf', label: 'Thời điểm' },
];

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
export const dashboardRoutes: Routes = [
  section('', {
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
];
