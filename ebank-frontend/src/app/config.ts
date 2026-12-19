/** The business backend (customers, accounts, credit requests, notifications) is reached through the gateway. */
export const API_URL = 'http://localhost:8888';

/** The AI agent (chatbot) is called directly: it is not behind the gateway. */
export const CHAT_URL = 'http://localhost:8060';

/** Keycloak (OpenID Connect): realm "ebank", public client "ebank-angular" (authorization code flow with PKCE). */
export const KEYCLOAK = {
  url: 'http://localhost:8180',
  realm: 'ebank',
  clientId: 'ebank-angular',
};
