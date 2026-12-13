import { Injectable } from '@angular/core';
import { CookieService } from 'ngx-cookie-service';

@Injectable({
  providedIn: 'root',
})
export class CookiesService {
  private _CookieService: CookieService;

  constructor(cookieService: CookieService) {
    this._CookieService = cookieService;
  }

  setCookie(name: string, value: any, expires?: Date) {
    this._CookieService.set(name, value, expires);
  }

  getCookie(name: string) {
    return this._CookieService.get(name);
  }

  deleteCookie(name: string) {
    this._CookieService.delete(name);
  }
}
