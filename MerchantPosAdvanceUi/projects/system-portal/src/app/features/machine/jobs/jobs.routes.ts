import { Routes } from '@angular/router';
import { SystemFieldDefinition } from '../../../shared/section-page.component';
import { section } from '../../../shared/section-route';

/** Route của feature, tách khỏi app.routes.ts để sửa độc lập. */
const JOB_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'jobType', label: 'Loại job' },
  { key: 'status', label: 'Trạng thái' },
  { key: 'ownerModule', label: 'Module sở hữu' },
  { key: 'attemptNo', label: 'Lần thử' },
  { key: 'progressPercent', label: 'Tiến độ (%)' },
  { key: 'errorCode', label: 'Mã lỗi' },
  { key: 'updatedAt', label: 'Cập nhật cuối' },
];

const DEAD_LETTER_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'topic', label: 'Topic' },
  { key: 'errorCode', label: 'Mã lỗi' },
  { key: 'eventId', label: 'Mã sự kiện' },
  { key: 'createdAt', label: 'Thời điểm' },
  { key: 'deadLetterId', label: 'Mã dead-letter' },
];
export const machineJobsRoutes: Routes = [
  section('', {
        title: 'Job Management, Retry/Cancel/Resume/DLQ',
        description:
          'Danh sách job và dead-letter; retry/cancel/replay qua API lệnh, resume chờ contract riêng.',
        panels: [
          { title: 'Công việc nền', loader: 'listJobs', fields: JOB_FIELDS },
          { title: 'Dead-letter (DLQ)', loader: 'listDeadLetters', fields: DEAD_LETTER_FIELDS },
        ],
      }),
];
