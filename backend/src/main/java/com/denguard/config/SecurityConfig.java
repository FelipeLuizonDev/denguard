package com.denguard.config;

import com.denguard.auth.service.TokenUserConverter;
import com.denguard.shared.security.RestAccessDeniedHandler;
import com.denguard.shared.security.RestAuthenticationEntryPoint;
import com.denguard.shared.security.WorkerKeyAuthenticationFilter;
import com.denguard.user.domain.Role;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;

/**
 * Segurança base da API: stateless, sem sessão, sem login por formulário e sem Basic.
 * CSRF desabilitado porque a autenticação será só por cabeçalho {@code Authorization}
 * (JWT, T1.02); se algum cliente passar a usar cookie, esta decisão precisa ser revista.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    /** Prefixo das rotas públicas, que respondem igual para qualquer pessoa. */
    static final String PUBLIC_PREFIX = "/api/public/";

    /**
     * API interna do worker de IA (ADR 0006): só a chave do cabeçalho {@code X-Worker-Key} autentica. Sem resource
     * server, então nenhum token de usuário vale aqui. Vem antes da cadeia geral.
     */
    @Bean
    @Order(1)
    SecurityFilterChain internalSecurity(HttpSecurity http, DenguardProperties properties,
            RestAuthenticationEntryPoint entryPoint, RestAccessDeniedHandler accessDeniedHandler) throws Exception {
        http.securityMatcher("/api/internal/**")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .addFilterBefore(new WorkerKeyAuthenticationFilter(properties.analysis().workerKey()),
                        AnonymousAuthenticationFilter.class)
                .authorizeHttpRequests(authorize -> authorize
                        .anyRequest().hasAuthority(WorkerKeyAuthenticationFilter.ROLE))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(accessDeniedHandler));
        return http.build();
    }

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, RestAuthenticationEntryPoint entryPoint,
            RestAccessDeniedHandler accessDeniedHandler, TokenUserConverter tokenUserConverter) throws Exception {
        http.cors(Customizer.withDefaults())
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/actuator/health", PUBLIC_PREFIX + "**", "/error").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/register", "/api/auth/login").permitAll()
                        // Regras por prefixo (T1.03); as demais rotas declaram o papel com @PreAuthorize
                        .requestMatchers("/api/agent/**").hasRole(Role.AGENT.name())
                        .requestMatchers("/api/admin/**").hasRole(Role.ADMIN.name())
                        // Atendida pela cadeia do worker (internalSecurity); fechada aqui por precaução
                        .requestMatchers("/api/internal/**").denyAll()
                        .anyRequest().authenticated())
                // JWT do ADR 0004; falhas de token usam o mesmo 401 e 403 em JSON
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(accessDeniedHandler)
                        .bearerTokenResolver(publicRoutesIgnoreToken())
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(tokenUserConverter)))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(accessDeniedHandler));
        return http.build();
    }

    /**
     * Lê o token do cabeçalho {@code Authorization}, exceto nas rotas públicas (T1.09, P3): lá a resposta não
     * depende de quem pede, e um token vencido ou inválido não pode impedir a leitura com 401.
     */
    static BearerTokenResolver publicRoutesIgnoreToken() {
        DefaultBearerTokenResolver header = new DefaultBearerTokenResolver();
        return request -> isPublic(request) ? null : header.resolve(request);
    }

    private static boolean isPublic(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return path.startsWith(PUBLIC_PREFIX);
    }

    /** BCrypt com custo padrão e salt aleatório (RNF02); o hash gravado começa com "$2". */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
