import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AuthService } from '../auth/auth.service';
import { fakeAuth } from '../testing/fake-auth';
import { AccessDenied } from './access-denied';

describe('AccessDenied', () => {
  it('explains that the profile may not open the page', () => {
    TestBed.configureTestingModule({
      imports: [AccessDenied],
      providers: [provideRouter([]), { provide: AuthService, useValue: fakeAuth(['CLIENT']).auth }],
    });
    const fixture = TestBed.createComponent(AccessDenied);
    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Accès refusé');
    expect(text).toContain('CLIENT');
  });
});
