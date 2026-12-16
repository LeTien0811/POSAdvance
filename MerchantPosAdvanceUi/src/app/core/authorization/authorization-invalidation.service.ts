import { Injectable } from '@angular/core';
import { Subject } from 'rxjs';
@Injectable({ providedIn: 'root' })
export class AuthorizationInvalidationService {
  readonly operationalShiftDenied = new Subject<void>();
  readonly denied = new Subject<number>();
}
