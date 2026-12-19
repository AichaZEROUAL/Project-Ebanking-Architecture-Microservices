import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService, Role } from './auth.service';

/**
 * Hides the pages of the other role. It is a convenience for the user: the servers refuse the calls anyway
 * (403), so nobody gets data by going around this guard.
 */
export const roleGuard =
  (role: Role): CanActivateFn =>
  () => (inject(AuthService).hasRole(role) ? true : inject(Router).createUrlTree(['/acces-refuse']));
