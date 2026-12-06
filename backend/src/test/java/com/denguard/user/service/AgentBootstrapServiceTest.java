package com.denguard.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.denguard.config.DenguardProperties;
import com.denguard.user.domain.Role;
import com.denguard.user.domain.User;
import com.denguard.user.repository.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Criação da conta de agente inicial na subida, com dependências simuladas (T1.03).
 */
class AgentBootstrapServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");
    private static final String EMAIL = "agente.inicial@exemplo.dev";
    private static final String PASSWORD = "senha-do-agente-321";

    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);
        when(passwordEncoder.encode(any())).thenReturn("$2a$10$hash");
    }

    private AgentBootstrapService service(String email, String password) {
        DenguardProperties properties = new DenguardProperties(
                new DenguardProperties.Jwt("s".repeat(32), "denguard-api", "denguard-clients", Duration.ofMinutes(30)),
                new DenguardProperties.Storage("./uploads"),
                new DenguardProperties.Cors(List.of()),
                new DenguardProperties.PurposeTerm("2026-12-v1"),
                new DenguardProperties.Bootstrap(new DenguardProperties.Bootstrap.Agent(email, password)),
                null,
                null);
        return new AgentBootstrapService(userRepository, passwordEncoder, properties, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void scn_rnf04_13_withoutConfiguredEmailNothingIsCreated() {
        service(null, null).run(null);

        verifyNoInteractions(userRepository);
    }

    @Test
    void scn_rnf04_11_createsActiveAgentWithNormalizedEmailAndNoTerm() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());

        service(" Agente.Inicial@Exemplo.DEV ", PASSWORD).run(null);

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(saved.capture());
        User agent = saved.getValue();
        assertThat(agent.getRole()).isEqualTo(Role.AGENT);
        assertThat(agent.isActive()).isTrue();
        assertThat(agent.getTokenVersion()).isZero();
        assertThat(agent.getEmail()).isEqualTo(EMAIL);
        assertThat(agent.getPasswordHash()).isEqualTo("$2a$10$hash");
        assertThat(agent.getPurposeTermVersion()).isNull();
        assertThat(agent.getPurposeTermAcceptedAt()).isNull();
        assertThat(agent.getCreatedAt()).isEqualTo(NOW);
    }

    @Test
    void scn_rnf04_12_existingAgentIsLeftUntouched() {
        User existing = User.newAgent(UUID.randomUUID(), "Agente de saúde", EMAIL, "$2a$10$antigo", NOW);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(existing));

        service(EMAIL, "outra-senha-do-agente").run(null);

        verify(userRepository, never()).saveAndFlush(any());
        verify(passwordEncoder, never()).encode(any());
        assertThat(existing.getPasswordHash()).isEqualTo("$2a$10$antigo");
    }

    @Test
    void scn_rnf04_14_emailOfCitizenPreventsStartupWithoutPromoting() {
        User citizen = User.newCitizen(UUID.randomUUID(), "Ana Souza", EMAIL, "$2a$10$cidada", "2026-12-v1", NOW);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(citizen));

        assertThatThrownBy(() -> service(EMAIL, PASSWORD).run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("denguard.bootstrap.agent.email")
                .hasMessageNotContaining(EMAIL);
        verify(userRepository, never()).saveAndFlush(any());
        assertThat(citizen.getRole()).isEqualTo(Role.CITIZEN);
    }
}
