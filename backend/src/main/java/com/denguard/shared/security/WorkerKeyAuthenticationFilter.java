package com.denguard.shared.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Autentica o worker de IA pela chave do cabeçalho {@value #HEADER} (ADR 0006). A comparação é feita sobre o
 * SHA-256 das duas chaves, em tempo constante. Sem chave configurada, ninguém é autenticado.
 * Usado só na cadeia de segurança de {@code /api/internal/**}.
 */
public class WorkerKeyAuthenticationFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Worker-Key";

    /** Papel do worker; não existe em {@code users} e não abre nenhuma rota de usuário. */
    public static final String ROLE = "ROLE_WORKER";

    private final byte[] expectedDigest;

    /**
     * @param workerKey chave configurada, ou {@code null} para recusar todos
     */
    public WorkerKeyAuthenticationFilter(String workerKey) {
        this.expectedDigest = workerKey == null ? null : sha256(workerKey);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String presented = request.getHeader(HEADER);
        if (expectedDigest != null && presented != null
                && MessageDigest.isEqual(expectedDigest, sha256(presented))) {
            SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                    "worker", null, List.of(new SimpleGrantedAuthority(ROLE))));
        }
        chain.doFilter(request, response);
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponível", e);
        }
    }
}
