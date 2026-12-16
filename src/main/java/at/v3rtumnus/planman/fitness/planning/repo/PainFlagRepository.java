package at.v3rtumnus.planman.fitness.planning.repo;

import at.v3rtumnus.planman.fitness.planning.entity.PainFlagEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PainFlagRepository extends JpaRepository<PainFlagEntity, Long> {

    List<PainFlagEntity> findByUserProfileIdAndResolvedOnIsNullOrderById(String userProfileId);
}
