import { Injectable, computed, signal } from '@angular/core';
import Keycloak from 'keycloak-js';
import { KEYCLOAK } from '../config';

export type Role = 'CLIENT' | 'ADVISOR';

/**
 * Sign-in with Keycloak (OpenID Connect, authorization code flow with PKCE). The whole application requires a
 * signed-in user: without a session the browser is sent to the Keycloak login page. The roles come from the
 * access token; they only decide what the interface shows, the real rights are enforced by the servers.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly keycloak = new Keycloak(KEYCLOAK);

  private readonly user = signal<{ username: string; fullName: string; roles: string[] } | null>(null);
  readonly username = computed(() => this.user()?.username ?? '');
  readonly fullName = computed(() => this.user()?.fullName ?? '');
  readonly roles = computed(() => this.user()?.roles ?? []);
  readonly isClient = computed(() => this.roles().includes('CLIENT'));
  readonly isAdvisor = computed(() => this.roles().includes('ADVISOR'));

  /** Called before the application starts: redirects to Keycloak when nobody is signed in. */
  async init(): Promise<void> {
    await this.keycloak.init({
      onLoad: 'login-required',
      pkceMethod: 'S256',
      checkLoginIframe: false, // the login state is checked with the token, not with a hidden iframe
    });
    this.readUser();
  }

  hasRole(role: Role): boolean {
    return this.roles().includes(role);
  }

  /** A token valid for at least 30 more seconds (refreshed when needed); sends the user to login if it cannot be. */
  async validToken(): Promise<string> {
    try {
      await this.keycloak.updateToken(30);
    } catch {
      await this.login();
    }
    return this.keycloak.token ?? '';
  }

  login(): Promise<void> {
    return this.keycloak.login();
  }

  logout(): Promise<void> {
    return this.keycloak.logout({ redirectUri: window.location.origin });
  }

  private readUser(): void {
    const token = this.keycloak.tokenParsed;
    if (!token) {
      return;
    }
    const roles: string[] = (token['realm_access'] as { roles?: string[] } | undefined)?.roles ?? [];
    const fullName = (token['name'] as string | undefined) ?? (token['preferred_username'] as string | undefined) ?? '';
    this.user.set({
      username: (token['preferred_username'] as string | undefined) ?? '',
      fullName,
      roles: roles.filter((r) => r === 'CLIENT' || r === 'ADVISOR' || r === 'BOT'),
    });
  }
}
