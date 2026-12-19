import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { App } from './app';
import { routes } from './app.routes';
import { AuthService } from './auth/auth.service';
import { fakeAuth } from './testing/fake-auth';

describe('App', () => {
  function create(roles: string[]) {
    const fake = fakeAuth(roles);
    TestBed.configureTestingModule({
      imports: [App],
      providers: [provideRouter(routes), { provide: AuthService, useValue: fake.auth }],
    });
    const fixture = TestBed.createComponent(App);
    return { fixture, page: fixture.nativeElement as HTMLElement, calls: fake.calls };
  }

  const links = (page: HTMLElement) => Array.from(page.querySelectorAll('.nav-link')).map((a) => a.textContent?.trim());

  it('should create the app', () => {
    expect(create(['CLIENT']).fixture.componentInstance).toBeTruthy();
  });

  it('shows only the home link to a customer', async () => {
    const { fixture, page } = create(['CLIENT']);
    await fixture.whenStable();
    expect(page.querySelector('.navbar-brand')?.textContent).toContain('E-Bank');
    expect(links(page)).toEqual(['Accueil']);
  });

  it('shows the accounts and the assistant to an advisor', async () => {
    const { fixture, page } = create(['ADVISOR']);
    await fixture.whenStable();
    expect(links(page)).toEqual(['Accueil', 'Comptes', 'Assistant']);
  });

  it('shows who is signed in, with the roles, in the user menu', async () => {
    const { fixture, page } = create(['CLIENT']);
    await fixture.whenStable();
    expect(page.querySelector('#userMenu')?.textContent).toContain('Aicha Client');
    expect(page.querySelector('.dropdown-item-text')?.textContent).toContain('client1 (CLIENT)');
  });

  it('signs out when "Se déconnecter" is clicked', async () => {
    const { fixture, page, calls } = create(['CLIENT']);
    await fixture.whenStable();
    (page.querySelector('.dropdown-item') as HTMLButtonElement).click();
    expect(calls.logouts).toBe(1);
  });
});
