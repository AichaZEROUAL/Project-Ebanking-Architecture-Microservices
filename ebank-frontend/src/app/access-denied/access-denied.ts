import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '../auth/auth.service';

@Component({
  imports: [RouterLink],
  selector: 'app-access-denied',
  templateUrl: './access-denied.html',
})
export class AccessDenied {
  protected readonly auth = inject(AuthService);
}
