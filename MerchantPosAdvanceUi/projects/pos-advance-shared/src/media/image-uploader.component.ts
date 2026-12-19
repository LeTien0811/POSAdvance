import {
  Component,
  computed,
  effect,
  input,
  OnDestroy,
  output,
  signal,
  untracked,
} from '@angular/core';
import { Observable, Subscription } from 'rxjs';
import { productImageThumbnailUrl } from './product-image-thumbnail';

/**
 * Giá trị ảnh sản phẩm (Media Đợt 2, Owner chốt): publicId null là
 * ảnh URL cũ read-only, có publicId là ảnh đã upload qua hệ thống,
 * gỡ ảnh emit null. Preview dùng secureUrl qua thumbnail helper;
 * form cha Đợt 3B gửi publicId lên Backend verifyAndAttach. Adopt
 * mẫu SYSTEM chỉ kế thừa secureUrl read-only publicId=null.
 */
export interface ImageUploaderValue {
  publicId: string | null;
  secureUrl: string;
}

/**
 * Handler do trang cha cung cấp: chịu trách nhiệm endpoint theo miền,
 * header WorkingContext/miền SYSTEM, CSRF và đặt Idempotency-Key từ
 * key component truyền. Component không biết URL API, không import
 * service/interceptor/route của portal nào.
 */
export type ImageUploadHandler = (
  file: File,
  idempotencyKey: string,
) => Observable<ImageUploaderValue>;

const ACCEPTED_TYPES = new Set(['image/jpeg', 'image/png', 'image/webp']);
const ACCEPTED_EXTENSIONS = /\.(jpe?g|png|webp)$/i;

/**
 * app-image-uploader dùng chung hai portal, thuần input/output.
 * Component sinh Idempotency-Key khi chọn file, giữ nguyên key khi
 * retry cùng file, sinh key mới khi chọn file khác. Đổi contextKey,
 * gỡ/đổi file giữa chừng hoặc destroy đều hủy request; response về
 * muộn không ghi đè giá trị mới; uploadingChange luôn về false.
 */
@Component({
  selector: 'app-image-uploader',
  standalone: true,
  templateUrl: './image-uploader.component.html',
  styleUrl: './image-uploader.component.css',
})
export class ImageUploaderComponent implements OnDestroy {
  readonly value = input<ImageUploaderValue | null>(null);
  readonly disabled = input(false);
  readonly uploadHandler = input.required<ImageUploadHandler>();
  readonly contextKey = input<string>('');
  readonly maxFileBytes = input(2 * 1024 * 1024);

  readonly valueChange = output<ImageUploaderValue | null>();
  readonly uploadingChange = output<boolean>();

  protected readonly uploading = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly canRetry = signal(false);
  private readonly objectUrl = signal<string | null>(null);

  protected readonly previewSrc = computed(() => {
    const local = this.objectUrl();
    if (local) return local;
    const current = this.value();
    return current ? productImageThumbnailUrl(current.secureUrl) : null;
  });
  protected readonly isLegacyReadOnly = computed(
    () => this.value() !== null && this.value()?.publicId === null,
  );

  private subscription: Subscription | null = null;
  private uploadSeq = 0;
  private currentFile: File | null = null;
  private currentKey: string | null = null;
  private contextInitialized = false;

  constructor() {
    effect(() => {
      // Đổi context (WorkingContext/miền) hủy upload đang chạy và bỏ
      // kết quả về muộn; lần chạy đầu chỉ ghi nhận context ban đầu.
      // Chỉ contextKey là dependency: cancelUpload/clearPending đọc
      // uploading/objectUrl nên phải untracked, nếu không effect tự
      // chạy lại mỗi lần upload bắt đầu/kết thúc, tự hủy upload và
      // emit uploadingChange ngược lên form cha trong lúc render
      // (NG0101 ApplicationRef.tick recursively ở Đợt 3B).
      this.contextKey();
      if (!this.contextInitialized) {
        this.contextInitialized = true;
        return;
      }
      untracked(() => {
        this.cancelUpload();
        this.clearPending();
        this.errorMessage.set(null);
      });
    });
  }

  protected onFileInput(event: Event): void {
    const inputEl = event.target as HTMLInputElement;
    const file = inputEl.files?.[0] ?? null;
    inputEl.value = '';
    if (file) this.selectFile(file);
  }

  protected onDrop(event: DragEvent): void {
    event.preventDefault();
    if (this.disabled()) return;
    const file = event.dataTransfer?.files?.[0] ?? null;
    if (file) this.selectFile(file);
  }

  protected onDragOver(event: DragEvent): void {
    event.preventDefault();
  }

  /** Chọn file mới: validate trước, sinh key mới, upload ngay. */
  selectFile(file: File): void {
    if (this.disabled()) return;
    const invalid = this.validateFile(file);
    if (invalid) {
      this.errorMessage.set(invalid);
      this.canRetry.set(false);
      return;
    }
    this.currentFile = file;
    this.currentKey = crypto.randomUUID();
    this.startUpload();
  }

  /** Thử lại cùng file: giữ nguyên Idempotency-Key đã sinh. */
  retry(): void {
    if (this.disabled() || !this.currentFile || !this.currentKey) return;
    this.startUpload();
  }

  /** Gỡ ảnh: hủy upload đang chạy, emit null. */
  remove(): void {
    if (this.disabled()) return;
    this.cancelUpload();
    this.clearPending();
    this.errorMessage.set(null);
    this.valueChange.emit(null);
  }

  ngOnDestroy(): void {
    this.cancelUpload();
    this.revokeObjectUrl();
  }

  private startUpload(): void {
    const file = this.currentFile;
    const key = this.currentKey;
    if (!file || !key) return;
    this.cancelSubscriptionOnly();
    const seq = ++this.uploadSeq;
    this.errorMessage.set(null);
    this.canRetry.set(false);
    this.setObjectUrl(file);
    this.setUploading(true);
    let result$: Observable<ImageUploaderValue>;
    try {
      result$ = this.uploadHandler()(file, key);
    } catch {
      this.failUpload(seq);
      return;
    }
    this.subscription = result$.subscribe({
      next: (uploaded) => {
        if (seq !== this.uploadSeq) return;
        this.subscription = null;
        this.clearPending();
        this.setUploading(false);
        this.valueChange.emit(uploaded);
      },
      error: () => this.failUpload(seq),
    });
  }

  private failUpload(seq: number): void {
    if (seq !== this.uploadSeq) return;
    this.subscription = null;
    this.revokeObjectUrl();
    this.setUploading(false);
    // Giữ nguyên giá trị cũ, không emit giá trị nửa vời; cho retry
    // cùng file với cùng key.
    this.errorMessage.set('Upload ảnh không thành công, vui lòng thử lại.');
    this.canRetry.set(this.currentFile !== null);
  }

  private validateFile(file: File): string | null {
    const typeOk = ACCEPTED_TYPES.has(file.type)
      || (file.type === '' && ACCEPTED_EXTENSIONS.test(file.name));
    if (!typeOk) {
      return 'Chỉ chấp nhận ảnh JPEG, PNG hoặc WebP tĩnh.';
    }
    if (file.size <= 0) {
      return 'File ảnh trống.';
    }
    if (file.size > this.maxFileBytes()) {
      const mb = Math.round((this.maxFileBytes() / (1024 * 1024)) * 10) / 10;
      return `File ảnh vượt quá ${mb} MB cho phép.`;
    }
    return null;
  }

  private cancelUpload(): void {
    this.uploadSeq++;
    this.cancelSubscriptionOnly();
    this.revokeObjectUrl();
    if (this.uploading()) this.setUploading(false);
  }

  private cancelSubscriptionOnly(): void {
    this.subscription?.unsubscribe();
    this.subscription = null;
  }

  private clearPending(): void {
    this.currentFile = null;
    this.currentKey = null;
    this.canRetry.set(false);
    this.revokeObjectUrl();
  }

  private setUploading(value: boolean): void {
    // Không emit trùng trạng thái: form cha ghi signal uploading,
    // emit lặp trong change detection góp phần gây NG0101.
    if (this.uploading() === value) return;
    this.uploading.set(value);
    this.uploadingChange.emit(value);
  }

  private setObjectUrl(file: File): void {
    this.revokeObjectUrl();
    if (typeof URL !== 'undefined' && typeof URL.createObjectURL === 'function') {
      this.objectUrl.set(URL.createObjectURL(file));
    }
  }

  private revokeObjectUrl(): void {
    const current = this.objectUrl();
    if (current && typeof URL !== 'undefined'
      && typeof URL.revokeObjectURL === 'function') {
      URL.revokeObjectURL(current);
    }
    this.objectUrl.set(null);
  }
}
