import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AuthService } from '../auth/auth.service';
import { fakeAuth } from '../testing/fake-auth';
import { Home } from './home';

describe('Home', () => {
  function render(roles: string[]) {
    TestBed.configureTestingModule({
      imports: [Home],
      providers: [provideRouter([]), { provide: AuthService, useValue: fakeAuth(roles).auth }],
    });
    const fixture = TestBed.createComponent(Home);
    fixture.detectChanges();
    return (fixture.nativeElement as HTMLElement).textContent ?? '';
  }

  it('greets a customer and shows its profile', () => {
    const text = render(['CLIENT']);
    expect(text).toContain('Bonjour Aicha Client');
    expect(text).toContain('client1');
    expect(text).toContain('Client');
    expect(text).not.toContain('Conseiller');
  });

  it('shows the advisor profile', () => {
    expect(render(['ADVISOR'])).toContain('Conseiller');
  });

  it('offers a customer the credit pages, and an advisor does not get them', () => {
    const client = render(['CLIENT']);
    expect(client).toContain('Déposer une demande de crédit');
    expect(client).toContain('Mes demandes');
    expect(client).toContain('Mes notifications');
    expect(client).toContain('Associer Telegram');
    TestBed.resetTestingModule();
    const advisor = render(['ADVISOR']);
    expect(advisor).not.toContain('Déposer une demande');
    expect(advisor).toContain('Traiter les demandes');
    expect(advisor).toContain('Tableau de bord');
  });

  it('says so when the user has no role', () => {
    expect(render([])).toContain('aucun rôle');
  });
});
