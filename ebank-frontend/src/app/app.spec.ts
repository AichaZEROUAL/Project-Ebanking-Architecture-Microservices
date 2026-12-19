import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { App } from './app';
import { routes } from './app.routes';
import { AuthService } from './auth/auth.service';
import { LoadingService } from './services/loading.service';
import { API_URL } from './config';
import { fakeAuth } from './testing/fake-auth';
import { httpTestProviders } from './testing/http-test-setup';

describe('App', () => {
  function create(roles: string[]) {
    const fake = fakeAuth(roles);
    TestBed.configureTestingModule({
      imports: [App],
      providers: [provideRouter(routes), ...httpTestProviders(), { provide: AuthService, useValue: fake.auth }],
    });
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();   // starts the bell of a customer
    return { fixture, page: fixture.nativeElement as HTMLElement, calls: fake.calls, http: TestBed.inject(HttpTestingController) };
  }

  const links = (page: HTMLElement) => Array.from(page.querySelectorAll('.nav-link')).map((a) => a.textContent?.replace(/\s+\d+$/, '').trim());
  const tick = () => new Promise((resolve) => setTimeout(resolve));
  const unreadCall = (http: HttpTestingController) => http.expectOne(`${API_URL}/notifications/mine/unread-count`);

  it('should create the app', async () => {
    const { fixture, http } = create(['CLIENT']);
    await tick();
    unreadCall(http).flush({ unread: 0 });
    expect(fixture.componentInstance).toBeTruthy();
  });

  it('shows the customer space to a customer, and not the advisor pages', async () => {
    const { fixture, page, http } = create(['CLIENT']);
    await tick();
    unreadCall(http).flush({ unread: 0 });
    await fixture.whenStable();
    fixture.detectChanges();

    expect(page.querySelector('.navbar-brand')?.textContent).toContain('E-Bank');
    expect(links(page)).toEqual(['Accueil', 'Nouvelle demande', 'Mes demandes', 'Telegram', 'Notifications']);
  });

  it('shows the advisor space, the accounts and the assistant to an advisor, who has no notification bell', async () => {
    const { fixture, page, http } = create(['ADVISOR']);
    await fixture.whenStable();

    expect(links(page)).toEqual(['Accueil', 'Demandes', 'Tableau de bord', 'Comptes', 'Assistant']);
    await tick();
    http.expectNone(`${API_URL}/notifications/mine/unread-count`);
  });

  it('shows the number of unread notifications on the bell', async () => {
    const { fixture, page, http } = create(['CLIENT']);
    await tick();
    unreadCall(http).flush({ unread: 3 });
    await fixture.whenStable();
    fixture.detectChanges();

    expect(page.querySelector('#unread-badge')?.textContent).toBe('3');
  });

  it('refreshes the bell without turning the spinner of the page', async () => {
    const { fixture, http } = create(['CLIENT']);
    await tick();
    const loading = TestBed.inject(LoadingService);

    expect(loading.isLoading()).toBe(false);   // the call of the bell is in progress, in the background
    unreadCall(http).flush({ unread: 1 });
    await fixture.whenStable();
  });

  it('shows no badge when every notification has been read', async () => {
    const { fixture, page, http } = create(['CLIENT']);
    await tick();
    unreadCall(http).flush({ unread: 0 });
    await fixture.whenStable();
    fixture.detectChanges();

    expect(page.querySelector('#unread-badge')).toBeNull();
  });

  it('keeps working when the notification service is stopped', async () => {
    const { fixture, page, http } = create(['CLIENT']);
    await tick();
    unreadCall(http).flush('down', { status: 503, statusText: 'Service Unavailable' });
    await fixture.whenStable();
    fixture.detectChanges();

    expect(page.querySelector('#unread-badge')).toBeNull();
    expect(links(page)).toContain('Notifications');
  });

  it('shows who is signed in, with the roles, in the user menu', async () => {
    const { fixture, page, http } = create(['CLIENT']);
    await tick();
    unreadCall(http).flush({ unread: 0 });
    await fixture.whenStable();
    expect(page.querySelector('#userMenu')?.textContent).toContain('Aicha Client');
    expect(page.querySelector('.dropdown-item-text')?.textContent).toContain('client1 (CLIENT)');
    fixture.detectChanges();
  });

  it('signs out when "Se déconnecter" is clicked', async () => {
    const { fixture, page, calls, http } = create(['ADVISOR']);
    await fixture.whenStable();
    (page.querySelector('.dropdown-item') as HTMLButtonElement).click();
    expect(calls.logouts).toBe(1);
    await tick();
    http.verify();
    fixture.detectChanges();
  });
});
