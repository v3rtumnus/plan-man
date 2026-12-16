package at.v3rtumnus.planman.fitness.device;

import at.v3rtumnus.planman.fitness.FitnessProblem;
import at.v3rtumnus.planman.fitness.device.entity.Device;
import at.v3rtumnus.planman.fitness.device.entity.PairingCode;
import at.v3rtumnus.planman.fitness.device.repo.DeviceRepository;
import at.v3rtumnus.planman.fitness.device.repo.PairingCodeRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/**
 * Pairing of the training app (§ 6.4): a one-time code shown in plan-man (10 minutes) is exchanged for a device token
 * (256 random bits). Only SHA-256 hashes are stored; revocation is immediate.
 */
@Slf4j
@Service
public class DeviceService {

    static final Duration CODE_VALIDITY = Duration.ofMinutes(10);
    static final Duration SEEN_INTERVAL = Duration.ofHours(1);
    /** No 0/O and 1/I: the code may be typed. */
    static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    static final int CODE_LENGTH = 8;
    static final int TOKEN_BYTES = 32;
    static final int NAME_LENGTH = 60;

    private final DeviceRepository deviceRepository;
    private final PairingCodeRepository codeRepository;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public DeviceService(DeviceRepository deviceRepository, PairingCodeRepository codeRepository, Clock clock) {
        this.deviceRepository = deviceRepository;
        this.codeRepository = codeRepository;
        this.clock = clock;
    }

    /** The paired device and its user. */
    public record Paired(Device device, String token) {
    }

    /** A new pairing code (plain, shown once) and when it expires. */
    public record NewCode(String code, LocalDateTime expiresAt) {
    }

    @Transactional
    public NewCode newCode(String user) {
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < CODE_LENGTH; i++) {
            code.append(CODE_ALPHABET.charAt(random.nextInt(CODE_ALPHABET.length())));
        }
        LocalDateTime now = LocalDateTime.now(clock);
        PairingCode row = new PairingCode();
        row.setUserProfileId(user);
        row.setCodeSha256(sha256(code.toString()));
        row.setCreatedAt(now);
        row.setExpiresAt(now.plus(CODE_VALIDITY));
        codeRepository.save(row);
        return new NewCode(code.toString(), row.getExpiresAt());
    }

    @Transactional(noRollbackFor = FitnessProblem.class)
    public Paired pair(String code, String deviceName, String appVersion) {
        PairingCode row = codeRepository.findByCodeSha256(sha256(code))
                .orElseThrow(() -> FitnessProblem.badRequest("Unbekannter Code."));
        LocalDateTime now = LocalDateTime.now(clock);
        if (row.getUsedAt() != null || !now.isBefore(row.getExpiresAt())) {
            throw FitnessProblem.gone("Der Code ist abgelaufen oder schon verwendet. Bitte in plan-man neu erzeugen.");
        }
        row.setUsedAt(now);
        codeRepository.save(row);
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Device device = new Device();
        device.setUserProfileId(row.getUserProfileId());
        String name = deviceName == null || deviceName.isBlank() ? "Gerät" : deviceName.trim();
        device.setName(name.length() > NAME_LENGTH ? name.substring(0, NAME_LENGTH) : name);
        device.setTokenSha256(sha256(token));
        device.setCreatedAt(now);
        device.setLastSeenAt(now);
        device.setLastAppVersion(appVersion);
        device = deviceRepository.save(device);
        log.info("Fitness device {} paired for {}", device.getId(), device.getUserProfileId());
        return new Paired(device, token);
    }

    /** The active device of a token; records when it was last seen (at most hourly). */
    @Transactional
    public Optional<Device> authenticate(String token, String appVersion) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        Optional<Device> device = deviceRepository.findByTokenSha256(sha256(token))
                .filter(d -> d.getRevokedAt() == null);
        device.ifPresent(d -> {
            LocalDateTime now = LocalDateTime.now(clock);
            boolean versionChanged = appVersion != null && !appVersion.equals(d.getLastAppVersion());
            if (d.getLastSeenAt() == null || !now.isBefore(d.getLastSeenAt().plus(SEEN_INTERVAL)) || versionChanged) {
                d.setLastSeenAt(now);
                if (appVersion != null) {
                    d.setLastAppVersion(appVersion.length() > 32 ? appVersion.substring(0, 32) : appVersion);
                }
                deviceRepository.save(d);
            }
        });
        return device;
    }

    @Transactional(readOnly = true)
    public List<Device> devices(String user) {
        return deviceRepository.findByUserProfileIdOrderByCreatedAtDesc(user);
    }

    @Transactional(readOnly = true)
    public Optional<Device> device(long id) {
        return deviceRepository.findById(id);
    }

    @Transactional
    public void revoke(String user, long id) {
        Device device = deviceRepository.findById(id).filter(d -> d.getUserProfileId().equals(user))
                .orElseThrow(() -> new IllegalArgumentException("Unbekanntes Gerät"));
        if (device.getRevokedAt() == null) {
            device.setRevokedAt(LocalDateTime.now(clock));
            deviceRepository.save(device);
            log.info("Fitness device {} of {} revoked", id, user);
        }
    }

    static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
