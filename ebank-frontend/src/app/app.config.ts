import { provideHttpClient, withFetch, withInterceptors } from '@angular/common/http';
import { registerLocaleData } from '@angular/common';
import localeFr from '@angular/common/locales/fr';
import { ApplicationConfig, LOCALE_ID, inject, provideAppInitializer, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideRouter } from '@angular/router';
import { provideMarkdown } from 'ngx-markdown';
import { routes } from './app.routes';
import { AuthService } from './auth/auth.service';
import { authInterceptor } from './auth/auth.interceptor';
import { loadingInterceptor } from './interceptors/loading.interceptor';

// numbers and dates are shown the French way (25 000,00 and 21/12/2026)
registerLocaleData(localeFr);

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    { provide: LOCALE_ID, useValue: 'fr' },
    // the application starts only once the user is signed in (Keycloak login page otherwise)
    provideAppInitializer(() => inject(AuthService).init()),
    provideRouter(routes),
    // withFetch: the fetch API lets the browser hand over the response while it is still being received
    provideHttpClient(withFetch(), withInterceptors([authInterceptor, loadingInterceptor])),
    provideMarkdown(),
  ],
};
