import { Routes } from '@angular/router';
import { MemberDirectoryPageComponent } from './member-directory.page';

/** Route feature thư mục member, tách khỏi app.routes.ts. */
export const memberDirectoryRoutes: Routes = [{ path: '', component: MemberDirectoryPageComponent }];
