import {
  Component,
  input,
  output,
  signal,
  computed,
  ElementRef,
  HostListener,
  inject,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';

@Component({
  selector: 'app-search-select',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './search-select.component.html',
  host: {
    class: 'relative block w-full',
  },
})
export class SearchSelectComponent {
  // Inputs
  items = input.required<any[]>();
  searchField = input<string>('name');
  displayField = input<string>('name');
  valueField = input<string>('id');
  placeholder = input<string>('Chọn một tùy chọn...');
  selectedValue = input<any>(null);
  disabled = input<boolean>(false);

  // Outputs
  selectionChange = output<any>();

  // Internal State
  isOpen = signal(false);
  searchQuery = signal('');

  private readonly elementRef = inject(ElementRef);

  // Derived State: Lọc theo searchField
  filteredItems = computed(() => {
    const q = this.searchQuery().toLowerCase().trim();
    const raw = this.items();
    const list = Array.isArray(raw) ? raw : [];
    if (!q) return list;

    const field = this.searchField();
    return list.filter((item) => {
      const val = item?.[field];
      return val ? String(val).toLowerCase().includes(q) : false;
    });
  });

  // Derived State: Text hiển thị trên select box
  selectedDisplayText = computed(() => {
    const val = this.selectedValue();
    if (!val) return null;

    const raw = this.items();
    const list = Array.isArray(raw) ? raw : [];
    const vField = this.valueField();
    const dField = this.displayField();

    const selectedItem = list.find((item) => item?.[vField] === val);
    return selectedItem ? selectedItem[dField] : null;
  });

  toggleDropdown() {
    if (this.disabled()) return;
    this.isOpen.update((v) => !v);
    if (!this.isOpen()) {
      this.searchQuery.set('');
    }
  }

  selectItem(item: any) {
    const value = item[this.valueField()];
    this.selectionChange.emit(value);
    this.isOpen.set(false);
    this.searchQuery.set('');
  }

  // Click outside to close
  @HostListener('document:click', ['$event'])
  onClickOutside(event: Event) {
    if (!this.elementRef.nativeElement.contains(event.target)) {
      this.isOpen.set(false);
      this.searchQuery.set('');
    }
  }
}
