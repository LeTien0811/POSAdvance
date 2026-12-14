import { Component } from '@angular/core';
import { LandingV5Component } from '../v5/landing-v5.component';

/**
 * Trang Landing chính sử dụng POSAdvance Landing Experience V5 (8 Scenes).
 * Các component legacy (Home/Benefits/OurMission/Footer) được giữ nguyên để rollback nhanh nếu cần.
 */
@Component({
  selector: 'app-landing',
  standalone: true,
  imports: [LandingV5Component],
  templateUrl: './main.component.html',
})
export class MainLanding {}
