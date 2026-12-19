package org.aichazeroual.creditservice.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

import java.time.Clock;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * OAuth 2.0 resource server: every call needs a Keycloak access token, and the rights are enforced here, on
 * the server, whatever the Angular application shows.
 */
@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)      // stateless API with bearer tokens, no cookies
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health/**").permitAll()
                        // the MCP server (tools of the Telegram bot): only the service account of the bot
                        .requestMatchers("/mcp", "/mcp/**").hasRole("BOT")
                        // linking of the Telegram account of a customer, from Angular
                        .requestMatchers(HttpMethod.POST, "/telegram-link/code").hasRole("CLIENT")
                        .requestMatchers(HttpMethod.GET, "/telegram-link").hasRole("CLIENT")
                        .requestMatchers(HttpMethod.DELETE, "/telegram-link").hasRole("CLIENT")
                        // customer
                        .requestMatchers(HttpMethod.POST, "/credit-requests").hasRole("CLIENT")
                        .requestMatchers(HttpMethod.GET, "/credit-requests/mine").hasRole("CLIENT")
                        // advisor
                        .requestMatchers(HttpMethod.GET, "/credit-requests").hasRole("ADVISOR")
                        .requestMatchers(HttpMethod.GET, "/credit-requests/stats").hasRole("ADVISOR")   // before the rule on one request
                        .requestMatchers(HttpMethod.POST, "/credit-requests/*/decision").hasRole("ADVISOR")
                        // one request: customer (own request only, checked by the service) or advisor
                        .requestMatchers(HttpMethod.GET, "/credit-requests/*").hasAnyRole("CLIENT", "ADVISOR")
                        .anyRequest().denyAll())
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())));
        return http.build();
    }

    /** Keycloak puts the realm roles (CLIENT, ADVISOR, BOT) in the claim realm_access.roles. */
    @Bean
    JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            Map<String, Object> realmAccess = jwt.getClaim("realm_access");
            if (realmAccess == null || !(realmAccess.get("roles") instanceof Collection<?> roles)) {
                return List.of();
            }
            return roles.stream()
                    .map(role -> new SimpleGrantedAuthority("ROLE_" + role))
                    .map(a -> (org.springframework.security.core.GrantedAuthority) a)
                    .toList();
        });
        converter.setPrincipalClaimName("preferred_username");
        return converter;
    }

    @Bean
    Clock clock(@Value("${app.time-zone:}") String timeZone) {
        // the zone turns the dates of the dashboard filter into instants
        return timeZone.isBlank() ? Clock.systemDefaultZone() : Clock.system(ZoneId.of(timeZone.trim()));
    }
}
