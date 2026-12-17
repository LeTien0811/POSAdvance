import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { GroupCapabilitySelectionComponent } from '../../../workspace-start/group-capability-selection.component';
import { AuthService } from '../../../../core/services/merchants/auth.service';

/**
 * DEC-QA-UI-09: Group Capability Configuration thuộc phân hệ cấu hình
 * hệ thống cấp Group trong Dashboard Shell thống nhất, không còn nằm ở
 * Workspace Start. Backend vẫn là nguồn xác định capability/permission.
 */
@Component({
  selector: 'app-group-capability-config',
  standalone: true,
  imports: [GroupCapabilitySelectionComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="w-full max-w-4xl mx-auto p-3 sm:p-5 md:p-6 space-y-4">
      <header class="space-y-1">
        <span class="pos-status">Cấu hình hệ thống cấp Group</span>
        <h1 class="title-h2 m-0">Phân hệ vận hành</h1>
        @if (group(); as currentGroup) {
          <p class="body-small m-0">{{ currentGroup.name }}</p>
        }
      </header>
      @if (group(); as currentGroup) {
        <app-group-capability-selection [groupId]="currentGroup.id" />
      } @else {
        <div role="alert" class="pos-surface p-6">
          Chưa xác định được Group trong ngữ cảnh hiện tại. Hãy chọn không gian hệ thống ở thanh bên.
        </div>
      }
    </section>
  `,
})
export class GroupCapabilityConfigPage {
  private readonly auth = inject(AuthService);
  readonly group = computed(() => this.auth.groupWorkspace() ?? this.auth.groupInfo());
}
