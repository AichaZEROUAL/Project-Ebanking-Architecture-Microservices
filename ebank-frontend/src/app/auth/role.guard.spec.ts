import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, Router, RouterStateSnapshot, UrlTree, provideRouter } from '@angular/router';
import { fakeAuth } from '../testing/fake-auth';
import { AuthService } from './auth.service';
import { roleGuard } from './role.guard';
import { routes } from '../app.routes';

describe('roleGuard', () => {
  function run(roles: string[], required: 'CLIENT' | 'ADVISOR') {
    TestBed.resetTestingModule();   // each call builds its own user
    TestBed.configureTestingModule({
      providers: [provideRouter([]), { provide: AuthService, useValue: fakeAuth(roles).auth }],
    });
    return TestBed.runInInjectionContext(() =>
      roleGuard(required)({} as ActivatedRouteSnapshot, {} as RouterStateSnapshot),
    );
  }

  it('lets an advisor open an advisor page', () => {
    expect(run(['ADVISOR'], 'ADVISOR')).toBe(true);
  });

  it('sends a customer who opens an advisor page to the "access denied" page', () => {
    const result = run(['CLIENT'], 'ADVISOR');
    expect(result).toBeInstanceOf(UrlTree);
    expect(TestBed.inject(Router).serializeUrl(result as UrlTree)).toBe('/acces-refuse');
  });

  it('sends an advisor who opens a customer page to the "access denied" page', () => {
    expect(run(['ADVISOR'], 'CLIENT')).toBeInstanceOf(UrlTree);
  });

  it('refuses a user without role', () => {
    expect(run([], 'ADVISOR')).toBeInstanceOf(UrlTree);
    expect(run([], 'CLIENT')).toBeInstanceOf(UrlTree);
  });

  describe('the routes of the application', () => {
    function canOpen(path: string, roles: string[]) {
      const route = routes.find((r) => r.path === path)!;
      TestBed.resetTestingModule();
      TestBed.configureTestingModule({
        providers: [provideRouter([]), { provide: AuthService, useValue: fakeAuth(roles).auth }],
      });
      return TestBed.runInInjectionContext(() =>
        (route.canActivate as unknown as ((...a: unknown[]) => unknown)[]).every(
          (guard) => guard({} as ActivatedRouteSnapshot, {} as RouterStateSnapshot) === true,
        ),
      );
    }

    it.each(['nouvelle-demande', 'mes-demandes', 'notifications', 'telegram'])('%s is for customers only', (path) => {
      expect(canOpen(path, ['CLIENT'])).toBe(true);
      expect(canOpen(path, ['ADVISOR'])).toBe(false);
    });

    it.each(['demandes', 'tableau-de-bord', 'comptes', 'assistant'])('%s is for advisors only', (path) => {
      expect(canOpen(path, ['ADVISOR'])).toBe(true);
      expect(canOpen(path, ['CLIENT'])).toBe(false);
    });
  });
});
