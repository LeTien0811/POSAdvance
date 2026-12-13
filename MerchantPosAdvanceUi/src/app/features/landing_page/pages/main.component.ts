import { Component } from '@angular/core';
import { HomeComponentLanding } from '../components/home/home.component';
import { BenefitsComponentLanding } from '../components/benefits/benefits.component';
import { OurMissionComponentLanding } from '../components/our_mission/our-mission.component';
import { FooterComponent } from '../components/footer/footer.component';
@Component({
  selector: 'app-landing',
  imports: [
    HomeComponentLanding,
    BenefitsComponentLanding,
    OurMissionComponentLanding,
    FooterComponent,
  ],
  templateUrl: './main.component.html',
})
export class MainLanding {}
