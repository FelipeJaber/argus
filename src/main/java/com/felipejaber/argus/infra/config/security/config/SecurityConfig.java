package com.felipejaber.argus.infra.config.security.config;

import java.time.Clock;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import com.felipejaber.argus.infra.config.security.auth.AuthRateLimitFilter;
import com.felipejaber.argus.infra.config.security.auth.JwtAuthenticationProvider;
import com.felipejaber.argus.infra.config.security.auth.JwtFilter;

/**
 * API stateless: cada requisição se autentica com {@code Authorization: Bearer <access token>}.
 * Login (senha e código do MFA), refresh e logout são públicos (refresh e logout usam o cookie HttpOnly do refresh
 * token). As rotas que conferem senha ou código têm limite de requisições por IP.
 * Para restringir por perfil use {@code @PreAuthorize("hasRole('REVIEWER')")} (habilitado aqui).
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    public static final String AUTH_BASE = "/api/auth/v1";

    private static final Set<String> PUBLIC_AUTH_PATHS = Set.of(
            AUTH_BASE + "/login", AUTH_BASE + "/login/verify", AUTH_BASE + "/refresh", AUTH_BASE + "/logout");

    /** Rotas que conferem senha ou código: têm limite de requisições por IP. */
    private static final Set<String> RATE_LIMITED_PATHS = Set.of(
            AUTH_BASE + "/login", AUTH_BASE + "/login/verify", AUTH_BASE + "/password");

    private static final String[] PUBLIC_GET_PATHS = {
            // Frontend estático (src/main/resources/static)
            "/", "/index.html", "/favicon.svg", "/assets/**",
            // Swagger / OpenAPI
            "/api-docs", "/api-docs/**", "/api/swagger", "/api/swagger/**", "/api/swagger-ui/**", "/swagger-ui/**"
    };

    /** BCrypt por padrão, com prefixo {@code {bcrypt}} para permitir trocar de algoritmo no futuro. */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, JwtAuthenticationProvider jwtAuthenticationProvider,
            ProblemSecurityHandler problems, Clock clock,
            @Value("${argus.security.rate-limit.per-minute:30}") int authRequestsPerMinute) throws Exception {
        AuthenticationManager authenticationManager = new ProviderManager(jwtAuthenticationProvider);
        JwtFilter jwtFilter = new JwtFilter(authenticationManager, problems, PUBLIC_AUTH_PATHS);
        AuthRateLimitFilter rateLimit = new AuthRateLimitFilter(RATE_LIMITED_PATHS, authRequestsPerMinute, clock);

        http
                // Sem sessão HTTP nem cookie de autenticação nas rotas protegidas => CSRF não se aplica.
                // O cookie do refresh token é SameSite=Strict e restrito a /api/auth/v1.
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable())
                .logout(logout -> logout.disable())
                .requestCache(cache -> cache.disable())
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, PUBLIC_AUTH_PATHS.toArray(String[]::new)).permitAll()
                        .requestMatchers(HttpMethod.GET, PUBLIC_GET_PATHS).permitAll()
                        .requestMatchers("/error").permitAll()
                        .anyRequest().authenticated())
                .addFilterBefore(rateLimit, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(problems)
                        .accessDeniedHandler(problems));

        return http.build();
    }
}
