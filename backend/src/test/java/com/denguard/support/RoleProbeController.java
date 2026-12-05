package com.denguard.support;

import com.denguard.shared.security.AuthenticatedUser;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Rotas que existem só nos testes, uma em cada prefixo com regra de papel (T1.03).
 */
@RestController
public class RoleProbeController {

    @GetMapping("/api/agent/test/probe")
    public String agent(@AuthenticationPrincipal AuthenticatedUser user) {
        return user.role().name();
    }

    @GetMapping("/api/admin/test/probe")
    public String admin(@AuthenticationPrincipal AuthenticatedUser user) {
        return user.role().name();
    }

    @GetMapping("/api/internal/test/probe")
    public String internal() {
        return "ok";
    }

    @GetMapping("/api/test/citizen-only")
    @PreAuthorize("hasRole('CITIZEN')")
    public String citizenOnly(@AuthenticationPrincipal AuthenticatedUser user) {
        return user.role().name();
    }
}
