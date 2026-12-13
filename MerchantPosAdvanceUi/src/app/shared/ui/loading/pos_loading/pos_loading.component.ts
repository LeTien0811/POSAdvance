import { Component, input, output, OnInit, signal, effect, OnDestroy } from '@angular/core';

@Component({
  selector: 'app-pos-loading',
  standalone: true,
  templateUrl: './pos_loading.component.html',
  styleUrls: ['./pos_loading.component.css'],
  imports: [],
})
export class PosLoadingComponent implements OnInit, OnDestroy {
  // Input: Thời gian chạy tự động (mili-giây), mặc định 2000ms (2s)
  durationMs = input<number>(500);

  // Input: Tự động chạy hay chờ input ngoài
  autoStart = input<boolean>(true);

  // Input: Nhận % thủ công từ 0-100 (nếu không auto)
  manualProgress = input<number | null>(null);

  // Output: Sự kiện khi load xong 100%
  completed = output<void>();

  // Signal quản lý % hiện tại (0 -> 100)
  progress = signal<number>(0);
  private intervalId: any = null;

  constructor() {
    effect(() => {
      const val = this.manualProgress();
      if (val !== null && val !== undefined) {
        const clampedVal = Math.min(100, Math.max(0, Math.round(val)));
        this.progress.set(clampedVal);
        if (clampedVal >= 100) {
          this.completed.emit();
        }
      }
    });
  }

  ngOnInit(): void {
    if (this.autoStart()) {
      this.startSimulatedProgress();
    }
  }

  private startSimulatedProgress(): void {
    const totalTicks = 50;
    const intervalTime = Math.max(20, Math.floor(this.durationMs() / totalTicks));

    this.intervalId = setInterval(() => {
      this.progress.update((prev) => {
        if (prev >= 100) {
          this.clearTimer();
          setTimeout(() => this.completed.emit(), 200);
          return 100;
        }
        // Bước nhảy ngẫu nhiên từ 1% đến 4% để tạo cảm giác load mượt mà
        const increment = Math.floor(Math.random() * 3) + 1;
        const nextVal = Math.min(100, prev + increment);
        if (nextVal >= 100) {
          this.clearTimer();
          setTimeout(() => this.completed.emit(), 200);
        }
        return nextVal;
      });
    }, intervalTime);
  }

  private clearTimer(): void {
    if (this.intervalId) {
      clearInterval(this.intervalId);
      this.intervalId = null;
    }
  }

  ngOnDestroy(): void {
    this.clearTimer();
  }
}
