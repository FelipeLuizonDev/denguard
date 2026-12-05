package com.denguard.user.service;

import com.denguard.config.DenguardProperties;
import com.denguard.user.domain.Emails;
import com.denguard.user.domain.Role;
import com.denguard.user.domain.User;
import com.denguard.user.repository.UserRepository;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cria, na subida da API, a conta de agente inicial configurada em {@code denguard.bootstrap.agent.*}
 * (T1.03). É idempotente: um agente já existente não é alterado, nem a senha. Se o e-mail pertencer a uma
 * conta com outro papel, a API não sobe: um cidadão nunca é promovido por configuração.
 */
@Service
public class AgentBootstrapService implements ApplicationRunner {

    static final String AGENT_NAME = "Agente de saúde";

    private static final Logger log = LoggerFactory.getLogger(AgentBootstrapService.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final DenguardProperties.Bootstrap.Agent agent;
    private final Clock clock;

    public AgentBootstrapService(UserRepository userRepository, PasswordEncoder passwordEncoder,
            DenguardProperties properties, Clock clock) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.agent = properties.bootstrap().agent();
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!agent.enabled()) {
            return;
        }
        String email = Emails.normalize(agent.email());
        Optional<User> existing = userRepository.findByEmail(email);
        if (existing.isPresent()) {
            if (existing.get().getRole() != Role.AGENT) {
                // Sem o e-mail na mensagem (R7)
                throw new IllegalStateException("denguard.bootstrap.agent.email já pertence a uma conta que não é "
                        + "de agente; a conta não foi alterada");
            }
            log.info("Conta de agente inicial já existente; nada alterado");
            return;
        }
        // O PostgreSQL guarda microssegundos
        User created = User.newAgent(UUID.randomUUID(), AGENT_NAME, email, passwordEncoder.encode(agent.password()),
                clock.instant().truncatedTo(ChronoUnit.MICROS));
        userRepository.saveAndFlush(created);
        log.info("Conta de agente inicial criada");
    }
}
