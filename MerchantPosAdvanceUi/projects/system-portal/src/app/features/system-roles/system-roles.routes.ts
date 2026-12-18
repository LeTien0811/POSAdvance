import { Routes } from '@angular/router';
import { SystemRolesPageComponent } from './system-roles.page';

/** Route của feature, tách khỏi app.routes.ts để sửa độc lập. */
export const systemRolesRoutes: Routes = [{ path: '', component: SystemRolesPageComponent }];
