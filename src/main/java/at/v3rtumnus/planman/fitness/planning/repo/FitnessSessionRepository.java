package at.v3rtumnus.planman.fitness.planning.repo;

import at.v3rtumnus.planman.fitness.planning.entity.FitnessSession;
import at.v3rtumnus.planman.fitness.planning.entity.SessionStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface FitnessSessionRepository extends JpaRepository<FitnessSession, Long> {

    Optional<FitnessSession> findByIdAndUserProfileId(long id, String userProfileId);

    Optional<FitnessSession> findByUserProfileIdAndSequenceNo(String userProfileId, int sequenceNo);

    List<FitnessSession> findByUserProfileIdAndStatusInOrderBySequenceNo(String userProfileId,
                                                                         Collection<SessionStatus> statuses);
}
