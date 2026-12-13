import { Component, Input, Output, EventEmitter, signal } from '@angular/core';
import { CommonModule } from '@angular/common';

@Component({
  selector: 'app-search-bar',
  standalone: true,
  imports: [CommonModule],
  templateUrl: './search-bar.component.html'
})
export class SearchBarComponent {
  @Input() placeholder: string = 'Tìm kiếm...';
  @Output() search = new EventEmitter<string>();

  searchQuery = signal<string>('');

  onInput(event: Event) {
    const value = (event.target as HTMLInputElement).value;
    this.searchQuery.set(value);
    this.search.emit(value);
  }

  clearSearch() {
    this.searchQuery.set('');
    this.search.emit('');
  }
}
