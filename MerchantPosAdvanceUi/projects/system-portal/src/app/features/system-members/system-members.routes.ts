import { Routes } from '@angular/router';
import { SystemMembersPageComponent } from './system-members.page';

/** Route của feature, tách khỏi app.routes.ts để sửa độc lập. */
export const systemMembersRoutes: Routes = [{ path: '', component: SystemMembersPageComponent }];
