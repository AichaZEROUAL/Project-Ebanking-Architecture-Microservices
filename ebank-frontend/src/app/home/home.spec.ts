import { TestBed } from '@angular/core/testing';
import { AuthService } from '../auth/auth.service';
import { fakeAuth } from '../testing/fake-auth';
import { Home } from './home';

describe('Home', () => {
  function render(roles: string[]) {
    TestBed.configureTestingModule({
      imports: [Home],
      providers: [{ provide: AuthService, useValue: fakeAuth(roles).auth }],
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

  it('says so when the user has no role', () => {
    expect(render([])).toContain('aucun rôle');
  });
});
