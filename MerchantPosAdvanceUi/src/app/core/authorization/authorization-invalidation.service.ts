import { Injectable } from '@angular/core';
import { Subject } from 'rxjs';
@Injectable({ providedIn: 'root' })
export class AuthorizationInvalidationService {
  readonly denied = new Subject<number>();
}
