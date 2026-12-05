package com.denguard.user.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Conta de usuário (tabela users). O {@link #toString()} não expõe nome, e-mail nem hash da senha.
 */
@Entity
@Table(name = "users")
public class User {

    @Id
    private UUID id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, length = 254)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role role;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "token_version", nullable = false)
    private int tokenVersion;

    @Column(name = "purpose_term_version", length = 30)
    private String purposeTermVersion;

    @Column(name = "purpose_term_accepted_at")
    private Instant purposeTermAcceptedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Exigido pelo JPA. */
    protected User() {
    }

    /**
     * Cria uma conta de cidadão ativa que aceitou o termo de finalidade no instante {@code now}.
     *
     * @param email já normalizado ({@link Emails#normalize})
     * @param passwordHash hash BCrypt, nunca a senha em texto puro
     */
    public static User newCitizen(UUID id, String name, String email, String passwordHash,
            String purposeTermVersion, Instant now) {
        User user = newActive(id, name, email, passwordHash, Role.CITIZEN, now);
        user.purposeTermVersion = Objects.requireNonNull(purposeTermVersion);
        user.purposeTermAcceptedAt = now;
        return user;
    }

    /**
     * Cria uma conta de agente de saúde ativa (conta de agente inicial, T1.03). Sem aceite de termo:
     * o termo de finalidade é do cidadão.
     *
     * @param email já normalizado ({@link Emails#normalize})
     * @param passwordHash hash BCrypt, nunca a senha em texto puro
     */
    public static User newAgent(UUID id, String name, String email, String passwordHash, Instant now) {
        return newActive(id, name, email, passwordHash, Role.AGENT, now);
    }

    private static User newActive(UUID id, String name, String email, String passwordHash, Role role,
            Instant now) {
        User user = new User();
        user.id = Objects.requireNonNull(id);
        user.name = Objects.requireNonNull(name);
        user.email = Objects.requireNonNull(email);
        user.passwordHash = Objects.requireNonNull(passwordHash);
        user.role = role;
        user.active = true;
        user.tokenVersion = 0;
        user.createdAt = Objects.requireNonNull(now);
        user.updatedAt = now;
        return user;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public Role getRole() {
        return role;
    }

    public boolean isActive() {
        return active;
    }

    public int getTokenVersion() {
        return tokenVersion;
    }

    public String getPurposeTermVersion() {
        return purposeTermVersion;
    }

    public Instant getPurposeTermAcceptedAt() {
        return purposeTermAcceptedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    @Override
    public boolean equals(Object other) {
        return this == other || (other instanceof User user && id != null && id.equals(user.id));
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }

    @Override
    public String toString() {
        return "User[id=" + id + ", role=" + role + ", active=" + active + "]";
    }
}
