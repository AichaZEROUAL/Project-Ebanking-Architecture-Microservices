import { provideHttpClient, withFetch, withInterceptors } from '@angular/common/http';
import { ApplicationConfig, inject, provideAppInitializer, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideRouter } from '@angular/router';
import { provideMarkdown } from 'ngx-markdown';
import { routes } from './app.routes';
import { AuthService } from './auth/auth.service';
import { authInterceptor } from './auth/auth.interceptor';
import { loadingInterceptor } from './interceptors/loading.interceptor';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    // the application starts only once the user is signed in (Keycloak login page otherwise)
    provideAppInitializer(() => inject(AuthService).init()),
    provideRouter(routes),
    // withFetch: the fetch API lets the browser hand over the response while it is still being received
    provideHttpClient(withFetch(), withInterceptors([authInterceptor, loadingInterceptor])),
    provideMarkdown(),
  ],
};
