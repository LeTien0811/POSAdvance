import { Component, Input, TemplateRef } from '@angular/core';
import { CommonModule } from '@angular/common';

/**
 * Component hiển thị danh sách dạng lưới (Grid/List) có thể tái sử dụng.
 * Nhận vào một mảng dữ liệu (items) và một template (itemTemplate) để render từng phần tử.
 */
@Component({
  selector: 'app-custom-list',
  standalone: true,
  imports: [CommonModule],
  templateUrl: './custom-list.component.html',
})
export class CustomListComponent<T> {
  // Mảng dữ liệu truyền vào từ component cha
  @Input() items: T[] = [];
  
  // Template hiển thị từng item do component cha định nghĩa
  @Input() itemTemplate!: TemplateRef<any>;
  
  // Class CSS cho container (mặc định là flex/grid tuỳ chọn)
  @Input() containerClass: string = 'grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4 w-full';
}
