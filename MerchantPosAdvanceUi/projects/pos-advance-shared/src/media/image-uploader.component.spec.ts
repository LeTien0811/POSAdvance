import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Observable, Subject, of, throwError } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import {
  ImageUploaderComponent,
  ImageUploaderValue,
} from './image-uploader.component';

/**
 * Media Đợt 2 Commit 2: contract app-image-uploader. Chưa chạy phía
 * Muse (NOT_RUN), Owner chạy test thư viện/hai portal local.
 */
describe('app-image-uploader (Media Đợt 2)', () => {
  let fixture: ComponentFixture<ImageUploaderComponent>;
  let component: ImageUploaderComponent;
  const uploaded: ImageUploaderValue = {
    publicId: 'posadvance/merchants/m1/products/abc',
    secureUrl: 'https://res.cloudinary.com/demo/image/upload/v1/posadvance/merchants/m1/products/abc.jpg',
  };

  function jpegFile(name = 'photo.jpg', size = 100): File {
    return new File([new Uint8Array(size)], name, { type: 'image/jpeg' });
  }

  beforeEach(async () => {
    vi.stubGlobal('URL', {
      ...URL,
      createObjectURL: vi.fn(() => 'blob:preview'),
      revokeObjectURL: vi.fn(),
    });
    await TestBed.configureTestingModule({
      imports: [ImageUploaderComponent],
    }).compileComponents();
    fixture = TestBed.createComponent(ImageUploaderComponent);
    component = fixture.componentInstance;
  });

  function setHandler(
    handler: (file: File, key: string) => Observable<ImageUploaderValue>,
  ): void {
    fixture.componentRef.setInput('uploadHandler', handler);
    fixture.detectChanges();
  }

  it('validate định dạng/dung lượng trước khi gọi handler', () => {
    const handler = vi.fn(() => of(uploaded));
    setHandler(handler);
    component.selectFile(new File(['x'], 'a.svg', { type: 'image/svg+xml' }));
    component.selectFile(jpegFile('big.jpg', 3 * 1024 * 1024));
    expect(handler).not.toHaveBeenCalled();
  });

  it('upload thành công emit {publicId, secureUrl} và khóa/mở uploadingChange', () => {
    const keys: string[] = [];
    setHandler((_file, key) => {
      keys.push(key);
      return of(uploaded);
    });
    const values: (ImageUploaderValue | null)[] = [];
    const uploading: boolean[] = [];
    component.valueChange.subscribe((v) => values.push(v));
    component.uploadingChange.subscribe((v) => uploading.push(v));
    component.selectFile(jpegFile());
    expect(values).toEqual([uploaded]);
    expect(uploading).toEqual([true, false]);
    expect(keys[0]).toBeTruthy();
  });

  it('retry cùng file giữ nguyên key, đổi file sinh key mới', () => {
    const keys: string[] = [];
    let attempt = 0;
    setHandler((_file, key) => {
      keys.push(key);
      attempt++;
      return attempt === 1 ? throwError(() => new Error('network')) : of(uploaded);
    });
    component.selectFile(jpegFile());
    component.retry();
    expect(keys[1]).toBe(keys[0]);
    component.selectFile(jpegFile('other.jpg'));
    expect(keys[2]).not.toBe(keys[0]);
  });

  it('lỗi upload giữ giá trị cũ, không emit, uploadingChange về false', () => {
    fixture.componentRef.setInput('value', {
      publicId: null,
      secureUrl: 'https://example.com/old.jpg',
    });
    setHandler(() => throwError(() => new Error('502')));
    const values: (ImageUploaderValue | null)[] = [];
    const uploading: boolean[] = [];
    component.valueChange.subscribe((v) => values.push(v));
    component.uploadingChange.subscribe((v) => uploading.push(v));
    component.selectFile(jpegFile());
    expect(values).toEqual([]);
    expect(uploading).toEqual([true, false]);
  });

  it('gỡ ảnh emit null; ảnh cũ publicId=null hiển thị read-only', () => {
    fixture.componentRef.setInput('value', {
      publicId: null,
      secureUrl: 'https://example.com/old.jpg',
    });
    setHandler(() => of(uploaded));
    fixture.detectChanges();
    const host = fixture.nativeElement as HTMLElement;
    expect(host.querySelector('img')?.getAttribute('src'))
      .toBe('https://example.com/old.jpg');
    expect(host.querySelector('input[type="text"]')).toBeNull();
    const values: (ImageUploaderValue | null)[] = [];
    component.valueChange.subscribe((v) => values.push(v));
    component.remove();
    expect(values).toEqual([null]);
  });

  it('đổi contextKey rồi upload không tự hủy chính upload (NG0101)', () => {
    // Regression Đợt 3B: effect context từng đọc uploading/objectUrl
    // khi hủy nên sau lần đổi context đầu tiên, mỗi lần upload bắt
    // đầu effect lại chạy và tự hủy upload, emit uploadingChange
    // ngược lên form cha trong lúc render.
    fixture.componentRef.setInput('contextKey', 'undefined:undefined');
    setHandler(() => of(uploaded));
    fixture.componentRef.setInput('contextKey', 'MERCHANT:m1');
    fixture.detectChanges();
    const values: (ImageUploaderValue | null)[] = [];
    const uploading: boolean[] = [];
    component.valueChange.subscribe((v) => values.push(v));
    component.uploadingChange.subscribe((v) => uploading.push(v));
    component.selectFile(jpegFile());
    fixture.detectChanges();
    expect(values).toEqual([uploaded]);
    expect(uploading).toEqual([true, false]);
  });

  it('đổi contextKey hủy upload, response muộn không ghi đè', () => {
    const pending = new Subject<ImageUploaderValue>();
    fixture.componentRef.setInput('contextKey', 'merchant-1');
    setHandler(() => pending.asObservable());
    const values: (ImageUploaderValue | null)[] = [];
    const uploading: boolean[] = [];
    component.valueChange.subscribe((v) => values.push(v));
    component.uploadingChange.subscribe((v) => uploading.push(v));
    component.selectFile(jpegFile());
    fixture.componentRef.setInput('contextKey', 'merchant-2');
    fixture.detectChanges();
    pending.next(uploaded);
    expect(values).toEqual([]);
    expect(uploading).toEqual([true, false]);
  });
});
