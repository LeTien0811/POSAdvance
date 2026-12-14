import { isPlatformBrowser } from '@angular/common';
import { Injectable, NgZone, OnDestroy, PLATFORM_ID, inject, signal } from '@angular/core';

/**
 * Dịch vụ hỗ trợ cuộn tự nhiên cho Landing Page POSAdvance (LANDING-02):
 * - Không dùng vòng lặp requestAnimationFrame, không sticky track kéo dài, không scroll hijacking.
 * - Nội dung hiển thị ngay lập tức; chỉ áp dụng hiệu ứng hiện nhẹ (fade/translate) qua IntersectionObserver.
 * - Theo dõi phân đoạn đang xem để làm nổi bật liên kết điều hướng trên thanh tiêu đề.
 * - Hỗ trợ đầy đủ prefers-reduced-motion và dọn sạch toàn bộ observer/listener khi rời trang.
 */
@Injectable()
export class LandingV5ScrollService implements OnDestroy {
  private readonly platformId = inject(PLATFORM_ID);
  private readonly ngZone = inject(NgZone);

  readonly activeSectionId = signal<string>('hero');
  readonly reducedMotion = signal<boolean>(false);

  private mounted = false;
  private rootEl: HTMLElement | null = null;
  private sections: HTMLElement[] = [];
  private revealItems: HTMLElement[] = [];
  private sectionObserver: IntersectionObserver | null = null;
  private revealObserver: IntersectionObserver | null = null;
  private reducedMotionQuery: MediaQueryList | null = null;

  private readonly onReducedMotionChange = (): void => {
    this.syncReducedMotion();
  };

  isMounted(): boolean {
    return this.mounted;
  }

  mount(rootEl: HTMLElement): void {
    if (this.mounted || !isPlatformBrowser(this.platformId)) {
      return;
    }

    this.mounted = true;
    this.rootEl = rootEl;
    this.sections = Array.from(rootEl.querySelectorAll<HTMLElement>('[data-section]'));
    this.revealItems = Array.from(rootEl.querySelectorAll<HTMLElement>('[data-reveal]'));

    rootEl.classList.add('pa-motion-ready');

    this.ngZone.runOutsideAngular(() => {
      this.reducedMotionQuery =
        typeof window.matchMedia === 'function'
          ? window.matchMedia('(prefers-reduced-motion: reduce)')
          : null;

      this.reducedMotionQuery?.addEventListener?.('change', this.onReducedMotionChange);
      this.syncReducedMotion();

      if (typeof IntersectionObserver !== 'undefined') {
        this.sectionObserver = new IntersectionObserver(
          (entries) => {
            let bestEntry: IntersectionObserverEntry | null = null;
            for (const entry of entries) {
              if (!entry.isIntersecting) {
                continue;
              }
              if (!bestEntry || entry.intersectionRatio > bestEntry.intersectionRatio) {
                bestEntry = entry;
              }
            }

            if (bestEntry) {
              const target = bestEntry.target as HTMLElement;
              const nextId = target.getAttribute('data-nav-id') || target.id;
              if (nextId && nextId !== this.activeSectionId()) {
                this.ngZone.run(() => this.activeSectionId.set(nextId));
              }
            }
          },
          { rootMargin: '-20% 0px -55% 0px', threshold: [0, 0.2, 0.5] },
        );

        for (const section of this.sections) {
          this.sectionObserver.observe(section);
        }

        if (!this.reducedMotion()) {
          this.revealObserver = new IntersectionObserver(
            (entries) => {
              for (const entry of entries) {
                if (entry.isIntersecting) {
                  const target = entry.target as HTMLElement;
                  target.classList.add('is-visible');
                  this.revealObserver?.unobserve(target);
                }
              }
            },
            { rootMargin: '0px 0px -48px 0px', threshold: 0.08 },
          );

          for (const item of this.revealItems) {
            this.revealObserver.observe(item);
          }
        }
      } else {
        this.revealAllImmediately();
      }
    });
  }

  scrollToSection(sectionId: string): void {
    if (!isPlatformBrowser(this.platformId) || !this.rootEl) {
      return;
    }
    const targetEl = this.rootEl.querySelector<HTMLElement>(`#${CSS.escape(sectionId)}`);
    if (!targetEl) {
      return;
    }
    targetEl.scrollIntoView({
      behavior: this.reducedMotion() ? 'auto' : 'smooth',
      block: 'start',
    });
  }

  unmount(): void {
    if (!this.mounted) {
      return;
    }

    this.sectionObserver?.disconnect();
    this.sectionObserver = null;

    this.revealObserver?.disconnect();
    this.revealObserver = null;

    if (isPlatformBrowser(this.platformId)) {
      this.reducedMotionQuery?.removeEventListener?.('change', this.onReducedMotionChange);
    }
    this.reducedMotionQuery = null;

    if (this.rootEl) {
      this.rootEl.classList.remove('pa-motion-ready', 'pa-reduced-motion');
    }
    for (const item of this.revealItems) {
      item.classList.remove('is-visible');
    }

    this.sections = [];
    this.revealItems = [];
    this.rootEl = null;
    this.mounted = false;
  }

  ngOnDestroy(): void {
    this.unmount();
  }

  private syncReducedMotion(): void {
    const isReduced = Boolean(this.reducedMotionQuery?.matches);
    this.rootEl?.classList.toggle('pa-reduced-motion', isReduced);

    if (this.reducedMotion() !== isReduced) {
      this.ngZone.run(() => this.reducedMotion.set(isReduced));
    }

    if (isReduced) {
      this.revealAllImmediately();
      this.revealObserver?.disconnect();
      this.revealObserver = null;
    }
  }

  private revealAllImmediately(): void {
    for (const item of this.revealItems) {
      item.classList.add('is-visible');
    }
  }
}
