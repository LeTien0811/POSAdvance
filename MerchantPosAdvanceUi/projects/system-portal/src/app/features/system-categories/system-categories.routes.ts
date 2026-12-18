import { Routes } from '@angular/router';
import { SystemFieldDefinition } from '../../shared/section-page.component';
import { section } from '../../shared/section-route';

/** Route của feature, tách khỏi app.routes.ts để sửa độc lập. */
const SYSTEM_CATEGORY_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'code', label: 'Mã' },
  { key: 'name', label: 'Tên' },
  { key: 'activityCode', label: 'Ngành' },
  { key: 'status', label: 'Trạng thái' },
  { key: 'sortOrder', label: 'Thứ tự' },
  { key: 'initialCategory', label: 'Danh mục khởi tạo' },
];
export const systemCategoriesRoutes: Routes = [
  section('', {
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
];
