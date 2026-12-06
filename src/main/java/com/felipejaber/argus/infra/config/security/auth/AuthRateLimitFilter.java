package com.felipejaber.argus.infra.config.security.auth;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Limite de requisições por IP nas rotas que conferem senha ou código (login, código do MFA e troca de senha): no
 * máximo {@code limit} por minuto (janela fixa). Complementa o bloqueio por conta: segura quem testa muitas contas
 * a partir do mesmo endereço. Acima do limite: 429 com {@code Retry-After}.
 *
 * <p>Em memória, por instância. Atrás de um proxy reverso, o IP precisa vir do proxy (server.forward-headers-strategy).
 */
public class AuthRateLimitFilter extends OncePerRequestFilter {

    private static final long WINDOW_MILLIS = 60_000;
    private static final int MAX_TRACKED_IPS = 10_000;

    private final Set<String> limitedPaths;
    private final int limit;
    private final Clock clock;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    public AuthRateLimitFilter(Set<String> limitedPaths, int limit, Clock clock) {
        this.limitedPaths = limitedPaths;
        this.limit = limit;
        this.clock = clock;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"POST".equals(request.getMethod())
                || !limitedPaths.contains(request.getRequestURI().substring(request.getContextPath().length()));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long now = clock.millis();
        if (windows.size() > MAX_TRACKED_IPS) {
            windows.values().removeIf(w -> now - w.start >= WINDOW_MILLIS);
        }
        Window window = windows.compute(request.getRemoteAddr(),
                (ip, current) -> current == null || now - current.start >= WINDOW_MILLIS
                        ? new Window(now, 1) : new Window(current.start, current.count + 1));
        if (window.count > limit) {
            long retryAfter = Math.max(1, (window.start + WINDOW_MILLIS - now + 999) / 1000);
            response.setStatus(429);
            response.setHeader("Retry-After", String.valueOf(retryAfter));
            response.setContentType("application/problem+json");
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write("""
                    {"type":"about:blank","title":"Too Many Requests","status":429,\
                    "detail":"Muitas tentativas em pouco tempo. Aguarde %d segundos e tente de novo.",\
                    "code":"RATE_LIMITED"}""".formatted(retryAfter));
            return;
        }
        chain.doFilter(request, response);
    }

    private record Window(long start, int count) {
    }
}
