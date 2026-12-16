package at.v3rtumnus.planman.fitness.logging.repo;

import at.v3rtumnus.planman.fitness.logging.entity.SessionLogEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface SessionLogRepository extends JpaRepository<SessionLogEntity, Long> {

    Optional<SessionLogEntity> findByUserProfileIdAndClientLogId(String userProfileId, String clientLogId);
}
