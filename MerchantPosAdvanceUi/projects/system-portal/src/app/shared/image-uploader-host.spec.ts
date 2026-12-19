import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import {
  ImageUploaderComponent,
  ImageUploaderValue,
  ImageUploadHandler,
} from '@pos-advance/shared';

/**
 * Media Đợt 2 Commit 2: test host System Portal dùng chung
 * app-image-uploader với handler giả đúng miền SYSTEM (endpoint
 * /api/v1/system/media/product-images, header miền SYSTEM do trang
 * cha gửi). Chưa gắn form Product mẫu (Đợt 3B), không trang demo
 * production. Chưa chạy phía Muse (NOT_RUN).
 */
@Component({
  selector: 'app-system-image-uploader-host',
  standalone: true,
  imports: [ImageUploaderComponent],
  template: `
    <app-image-uploader
      [value]="value"
      [uploadHandler]="handler"
      [contextKey]="contextKey"
      (valueChange)="value = $event"
    />
  `,
})
class SystemImageUploaderHostComponent {
  value: ImageUploaderValue | null = null;
  contextKey = 'SYSTEM';
  readonly calls: { endpoint: string; idempotencyKey: string }[] = [];
  readonly handler: ImageUploadHandler = (_file, idempotencyKey) => {
    this.calls.push({
      endpoint: '/api/v1/system/media/product-images',
      idempotencyKey,
    });
    return of({
      publicId: 'posadvance/system/products/abc',
      secureUrl: 'https://res.cloudinary.com/demo/image/upload/v1/posadvance/system/products/abc.jpg',
    });
  };
}

describe('System Portal host app-image-uploader (Media Đợt 2)', () => {
  it('upload qua handler miền SYSTEM và nhận publicId', async () => {
    await TestBed.configureTestingModule({
      imports: [SystemImageUploaderHostComponent],
    }).compileComponents();
    const fixture = TestBed.createComponent(SystemImageUploaderHostComponent);
    fixture.detectChanges();
    const uploader = fixture.debugElement.children[0]
      .componentInstance as ImageUploaderComponent;
    uploader.selectFile(new File([new Uint8Array(10)], 'a.jpg', {
      type: 'image/jpeg',
    }));
    expect(fixture.componentInstance.calls[0].endpoint)
      .toBe('/api/v1/system/media/product-images');
    expect(fixture.componentInstance.calls[0].idempotencyKey).toBeTruthy();
    expect(fixture.componentInstance.value?.publicId)
      .toBe('posadvance/system/products/abc');
  });
});
