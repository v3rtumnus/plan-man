package at.v3rtumnus.planman.fitness.device.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** A paired phone of the training app; only the token's SHA-256 is stored. */
@Entity
@Table(name = "FITNESS_DEVICE")
@Getter
@Setter
public class Device {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String userProfileId;

    private String name;

    private String tokenSha256;

    private LocalDateTime createdAt;

    private LocalDateTime lastSeenAt;

    private String lastAppVersion;

    private LocalDateTime revokedAt;
}
