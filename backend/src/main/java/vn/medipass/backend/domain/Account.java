package vn.medipass.backend.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "accounts")
public class Account {
    @Id
    public String id;

    @Column(nullable = false, unique = true, length = 190)
    public String email;

    @Column(nullable = false)
    public String passwordHash;

    @Column(nullable = false, length = 120)
    public String displayName;

    @Column(length = 160)
    public String organization;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    public Role role;

    @Column(nullable = false)
    public boolean enabled = true;

    @Column(nullable = false)
    public boolean doctorApproved;

    @Column(nullable = false)
    public int failedLoginAttempts;

    @Column(nullable = false, columnDefinition = "integer default 0")
    public int tokenVersion;

    public Long lockedUntilEpochMs;
}
