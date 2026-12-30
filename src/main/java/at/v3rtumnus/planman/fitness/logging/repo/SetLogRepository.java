package at.v3rtumnus.planman.fitness.logging.repo;

import at.v3rtumnus.planman.fitness.logging.entity.SetLogEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SetLogRepository extends JpaRepository<SetLogEntity, Long> {

    List<SetLogEntity> findByLogIdOrderById(long logId);

    List<SetLogEntity> findByLogIdInOrderById(java.util.Collection<Long> logIds);
}
