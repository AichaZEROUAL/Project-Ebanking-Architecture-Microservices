import { computed, signal } from '@angular/core';
import { AuthService, Role } from '../auth/auth.service';

/** A stand-in for AuthService in the tests: no Keycloak, the roles and the calls are under the test's control. */
export function fakeAuth(roles: string[], names = { username: 'client1', fullName: 'Aicha Client' }) {
  const roleList = signal(roles);
  const calls = { logins: 0, logouts: 0, tokenRequests: 0 };
  const auth = {
    username: signal(names.username),
    fullName: signal(names.fullName),
    roles: roleList,
    isClient: computed(() => roleList().includes('CLIENT')),
    isAdvisor: computed(() => roleList().includes('ADVISOR')),
    hasRole: (role: Role) => roleList().includes(role),
    validToken: async () => {
      calls.tokenRequests++;
      return 'test-token';
    },
    login: async () => {
      calls.logins++;
    },
    logout: async () => {
      calls.logouts++;
    },
  };
  return { auth: auth as unknown as AuthService, calls };
}
