import { registerLocaleData } from '@angular/common';
import localeFr from '@angular/common/locales/fr';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { LOCALE_ID } from '@angular/core';
import { loadingInterceptor } from '../interceptors/loading.interceptor';

registerLocaleData(localeFr);

/** HttpClient with the loading interceptor, answered by the test, and the French formats of the application. */
export const httpTestProviders = () => [
  provideHttpClient(withInterceptors([loadingInterceptor])),
  provideHttpClientTesting(),
  { provide: LOCALE_ID, useValue: 'fr' },
];

/** Text of an element with every kind of space (including the narrow no-break spaces of the French format) as a plain space. */
export const plain = (text: string | null | undefined) => (text ?? '').replace(/\s+/g, ' ').trim();
