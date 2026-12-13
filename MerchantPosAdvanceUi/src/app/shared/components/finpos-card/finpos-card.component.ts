import { Component, Input, ChangeDetectionStrategy } from '@angular/core';
import { CommonModule } from '@angular/common';

export type CardElevation = 0 | 1 | 2 | 3;
export type CardBadgeSeverity = 'success' | 'warn' | 'error' | 'info' | 'neutral';

@Component({
  selector: 'finpos-card',
  standalone: true,
  imports: [CommonModule],
  templateUrl: './finpos-card.component.html',
  styleUrls: ['./finpos-card.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class FinposCardComponent {
  @Input() title?: string;
  @Input() subtitle?: string;
  @Input() elevation: CardElevation = 1;
  @Input() loading: boolean = false;
  @Input() interactive: boolean = false;
  @Input() headerIcon?: string;
  @Input() badgeText?: string;
  @Input() badgeSeverity: CardBadgeSeverity = 'neutral';
}
