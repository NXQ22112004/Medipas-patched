package vn.medipass.backend.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "email_otp_challenges")
public class EmailOtpChallenge {
    @Id
    @Column(length = 190)
    public String email;

    @Column(nullable = false, length = 100)
    public String codeHash;

    @Column(nullable = false)
    public long expiresAtEpochMs;

    @Column(nullable = false)
    public long lastSentAtEpochMs;

    @Column(nullable = false)
    public int attempts;
}
