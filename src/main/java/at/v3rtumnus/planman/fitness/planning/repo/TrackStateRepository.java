package at.v3rtumnus.planman.fitness.planning.repo;

import at.v3rtumnus.planman.fitness.planning.entity.TrackState;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TrackStateRepository extends JpaRepository<TrackState, TrackState.Key> {

    List<TrackState> findByUserProfileId(String userProfileId);
}
