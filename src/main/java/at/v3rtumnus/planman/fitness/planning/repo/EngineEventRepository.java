package at.v3rtumnus.planman.fitness.planning.repo;

import at.v3rtumnus.planman.fitness.planning.entity.EngineEventEntity;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EngineEventRepository extends JpaRepository<EngineEventEntity, Long> {

    List<EngineEventEntity> findBySessionIdOrderById(long sessionId);

    List<EngineEventEntity> findByUserProfileIdOrderByIdDesc(String userProfileId, Limit limit);

    List<EngineEventEntity> findByUserProfileIdOrderById(String userProfileId);
}
