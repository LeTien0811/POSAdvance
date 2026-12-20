import { Routes } from '@angular/router';
import { SystemFieldDefinition } from '../../../shared/section-page.component';
import { section } from '../../../shared/section-route';
import { MachineRuntimePage } from './runtime.page';

/** Route của feature, tách khỏi app.routes.ts để sửa độc lập. */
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
export const machineRuntimeRoutes: Routes = [
  { ...section('', {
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
      }), component: MachineRuntimePage },
];
