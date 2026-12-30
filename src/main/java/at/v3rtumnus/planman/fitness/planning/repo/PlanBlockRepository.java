package at.v3rtumnus.planman.fitness.planning.repo;

import at.v3rtumnus.planman.fitness.planning.entity.BlockStatus;
import at.v3rtumnus.planman.fitness.planning.entity.PlanBlock;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PlanBlockRepository extends JpaRepository<PlanBlock, Long> {

    Optional<PlanBlock> findFirstByUserProfileIdAndStatusOrderByNumberDesc(String userProfileId, BlockStatus status);

    List<PlanBlock> findByUserProfileIdAndStatus(String userProfileId, BlockStatus status);

    List<PlanBlock> findByUserProfileIdOrderByNumber(String userProfileId);
}
