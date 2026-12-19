import { HttpClient, HttpContext, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { LoadingService } from '../services/loading.service';
import { BACKGROUND_REQUEST, loadingInterceptor } from './loading.interceptor';

describe('loadingInterceptor', () => {
  let http: HttpClient;
  let backend: HttpTestingController;
  let loading: LoadingService;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withInterceptors([loadingInterceptor])), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
    loading = TestBed.inject(LoadingService);
  });

  afterEach(() => backend.verify());

  it('shows the loading state while a request is in progress, and stops when it ends', () => {
    http.get('/data').subscribe();
    expect(loading.isLoading()).toBe(true);

    backend.expectOne('/data').flush([]);

    expect(loading.isLoading()).toBe(false);
  });

  it('stops the loading state when the request fails', () => {
    http.get('/data').subscribe({ error: () => undefined });
    backend.expectOne('/data').flush('boom', { status: 500, statusText: 'Server Error' });

    expect(loading.isLoading()).toBe(false);
  });

  it('does not show the loading state for a request made in the background', () => {
    http.get('/poll', { context: new HttpContext().set(BACKGROUND_REQUEST, true) }).subscribe();

    expect(loading.isLoading()).toBe(false);   // nobody waits for it: no spinner on the page
    backend.expectOne('/poll').flush({});
    expect(loading.isLoading()).toBe(false);
  });
});
