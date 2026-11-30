package com.felipejaber.argus.infra.config.security.auth;

import java.io.IOException;
import java.util.Set;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Lê {@code Authorization: Bearer <token>} e autentica a requisição. Sem o header, ela segue anônima (as regras
 * do SecurityConfig decidem). Token inválido ou de sessão encerrada responde 401 na hora.
 *
 * <p>Não é um bean: é criado no SecurityConfig para rodar só dentro da cadeia de segurança (um @Component seria
 * registrado também como filtro do servlet e rodaria duas vezes).
 */
public class JwtFilter extends OncePerRequestFilter {

    private static final String HEADER = "Authorization";
    private static final String PREFIX = "Bearer ";

    private final AuthenticationManager authenticationManager;
    private final AuthenticationEntryPoint entryPoint;
    private final Set<String> skippedPaths;

    /**
     * @param skippedPaths rotas públicas de autenticação: um access token vencido enviado junto não pode impedir,
     *                     por exemplo, o próprio refresh
     */
    public JwtFilter(AuthenticationManager authenticationManager, AuthenticationEntryPoint entryPoint,
            Set<String> skippedPaths) {
        this.authenticationManager = authenticationManager;
        this.entryPoint = entryPoint;
        this.skippedPaths = skippedPaths;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return skippedPaths.contains(request.getRequestURI().substring(request.getContextPath().length()));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HEADER);
        if (header == null || !header.startsWith(PREFIX)) {
            chain.doFilter(request, response);
            return;
        }

        try {
            // Ainda não autenticado: o JwtAuthenticationProvider valida o token e a sessão.
            Authentication result = authenticationManager.authenticate(
                    new JwtAuthenticationToken(header.substring(PREFIX.length()).trim()));
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(result);
            SecurityContextHolder.setContext(context);
        } catch (AuthenticationException e) {
            SecurityContextHolder.clearContext();
            entryPoint.commence(request, response, e);
            return;
        }
        chain.doFilter(request, response);
    }
}
