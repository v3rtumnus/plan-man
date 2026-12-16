package at.v3rtumnus.planman.fitness.device.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** A one-time code (10 minutes) that pairs a device; only its SHA-256 is stored. */
@Entity
@Table(name = "FITNESS_PAIRING_CODE")
@Getter
@Setter
public class PairingCode {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String userProfileId;

    private String codeSha256;

    private LocalDateTime createdAt;

    private LocalDateTime expiresAt;

    private LocalDateTime usedAt;
}
