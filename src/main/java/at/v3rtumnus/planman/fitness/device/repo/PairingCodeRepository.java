package at.v3rtumnus.planman.fitness.device.repo;

import at.v3rtumnus.planman.fitness.device.entity.PairingCode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PairingCodeRepository extends JpaRepository<PairingCode, Long> {

    Optional<PairingCode> findByCodeSha256(String codeSha256);
}
