import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { API_URL, CHAT_URL } from '../config';
import { fakeAuth } from '../testing/fake-auth';
import { AuthService } from './auth.service';
import { authInterceptor } from './auth.interceptor';

describe('authInterceptor', () => {
  let http: HttpClient;
  let backend: HttpTestingController;
  let calls: ReturnType<typeof fakeAuth>['calls'];

  beforeEach(() => {
    const fake = fakeAuth(['CLIENT']);
    calls = fake.calls;
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: fake.auth },
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  /** The token is obtained asynchronously, so the request reaches the backend a moment later. */
  async function nextRequest(url: string) {
    await new Promise((resolve) => setTimeout(resolve));
    return backend.expectOne(url);
  }

  it('adds the access token to the calls to the gateway', async () => {
    http.get(`${API_URL}/credit-requests/mine`).subscribe();
    const req = await nextRequest(`${API_URL}/credit-requests/mine`);
    expect(req.request.headers.get('Authorization')).toBe('Bearer test-token');
    req.flush([]);
  });

  it('adds the access token to the calls to the assistant', async () => {
    http.get(`${CHAT_URL}/chat/stream`).subscribe();
    const req = await nextRequest(`${CHAT_URL}/chat/stream`);
    expect(req.request.headers.get('Authorization')).toBe('Bearer test-token');
    req.flush('');
  });

  it('never sends the token to another site', async () => {
    http.get('https://other.example/data').subscribe();
    const req = backend.expectOne('https://other.example/data');
    expect(req.request.headers.has('Authorization')).toBe(false);
    expect(calls.tokenRequests).toBe(0);
    req.flush('');
  });

  it('asks for a (possibly refreshed) token for every call', async () => {
    http.get(`${API_URL}/a`).subscribe();
    (await nextRequest(`${API_URL}/a`)).flush([]);
    http.get(`${API_URL}/b`).subscribe();
    (await nextRequest(`${API_URL}/b`)).flush([]);
    expect(calls.tokenRequests).toBe(2);
  });

  it('sends the user to the login page when the server answers 401', async () => {
    let failed: number | undefined;
    http.get(`${API_URL}/x`).subscribe({ error: (e) => (failed = e.status) });
    (await nextRequest(`${API_URL}/x`)).flush('expired', { status: 401, statusText: 'Unauthorized' });
    expect(failed).toBe(401);
    expect(calls.logins).toBe(1);
  });

  it('does not sign in again for another error (403, 500)', async () => {
    http.get(`${API_URL}/x`).subscribe({ error: () => undefined });
    (await nextRequest(`${API_URL}/x`)).flush('no', { status: 403, statusText: 'Forbidden' });
    http.get(`${API_URL}/y`).subscribe({ error: () => undefined });
    (await nextRequest(`${API_URL}/y`)).flush('boom', { status: 500, statusText: 'Server Error' });
    expect(calls.logins).toBe(0);
  });
});
