import { ChangeDetectionStrategy, Component } from '@angular/core';
import { CommonModule } from '@angular/common';
import { NgIcon } from '@ng-icons/core';

@Component({
  selector: 'app-our-mission-component-landing',
  standalone: true,
  imports: [CommonModule],
  templateUrl: './our-mission.component.html',
  styleUrls: ['./our-mission.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OurMissionComponentLanding {}
