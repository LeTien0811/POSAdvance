import { Routes } from '@angular/router';
import { SystemSectionData, SystemSectionPageComponent } from './section-page.component';

/** Helper khai báo route khu vực dùng chung cho các feature System Portal. */
export function section(path: string, data: SystemSectionData): Routes[number] {
  return { path, component: SystemSectionPageComponent, data };
}
