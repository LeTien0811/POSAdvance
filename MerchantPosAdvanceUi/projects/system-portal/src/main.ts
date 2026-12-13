import 'zone.js';
import { bootstrapApplication } from '@angular/platform-browser';
import { appConfig } from './app/app.config';
import { App } from './app/app';

// Điểm vào riêng của System Portal, độc lập với Merchant Portal.
bootstrapApplication(App, appConfig).catch((err) => console.error(err));
