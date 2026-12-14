import { Component } from '@angular/core';
import { RouterOutlet } from '@angular/router';

/**
 * Shell route cho trang giới thiệu công khai.
 * Header V5 (adaptive light/dark + reading progress bar) được quản lý trọn vẹn trong LandingV5Component
 * để không trùng thanh điều hướng và cleanup sạch sẽ khi rời Landing Page.
 */
@Component({
  selector: 'layout-main',
  imports: [RouterOutlet],
  templateUrl: './main-layout.component.html',
})
export class MainLayout {}
