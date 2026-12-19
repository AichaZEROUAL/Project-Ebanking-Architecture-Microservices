import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, from, switchMap, throwError } from 'rxjs';
import { API_URL, CHAT_URL } from '../config';
import { AuthService } from './auth.service';

/**
 * Adds the access token to the calls to our own backends, and only to them: the token must never be sent to
 * another site. A 401 answer means the session is over: the user signs in again.
 */
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  if (!req.url.startsWith(API_URL) && !req.url.startsWith(CHAT_URL)) {
    return next(req);
  }
  const auth = inject(AuthService);
  return from(auth.validToken()).pipe(
    switchMap((token) => next(req.clone({ setHeaders: { Authorization: `Bearer ${token}` } }))),
    catchError((error: unknown) => {
      if (error instanceof HttpErrorResponse && error.status === 401) {
        void auth.login();
      }
      return throwError(() => error);
    }),
  );
};
