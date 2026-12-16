package at.v3rtumnus.planman.fitness.planning.repo;

import at.v3rtumnus.planman.fitness.planning.entity.UnlockedRung;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface UnlockedRungRepository extends JpaRepository<UnlockedRung, UnlockedRung.Key> {

    List<UnlockedRung> findByUserProfileId(String userProfileId);
}
