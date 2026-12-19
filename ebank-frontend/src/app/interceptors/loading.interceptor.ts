import { HttpContextToken, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { finalize } from 'rxjs';
import { LoadingService } from '../services/loading.service';

/**
 * Marks a request made in the background (a refresh nobody is waiting for, like the bell of the navbar): the page
 * must not show its "loading" spinner for it.
 */
export const BACKGROUND_REQUEST = new HttpContextToken<boolean>(() => false);

/** Marks every HTTP request as "in progress" until it succeeds, fails or is cancelled. */
export const loadingInterceptor: HttpInterceptorFn = (req, next) => {
  if (req.context.get(BACKGROUND_REQUEST)) {
    return next(req);
  }
  const loading = inject(LoadingService);
  loading.start();
  return next(req).pipe(finalize(() => loading.stop()));
};
