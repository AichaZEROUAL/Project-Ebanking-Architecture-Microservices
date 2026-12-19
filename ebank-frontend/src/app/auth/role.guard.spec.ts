import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, Router, RouterStateSnapshot, UrlTree, provideRouter } from '@angular/router';
import { fakeAuth } from '../testing/fake-auth';
import { AuthService } from './auth.service';
import { roleGuard } from './role.guard';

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
});
