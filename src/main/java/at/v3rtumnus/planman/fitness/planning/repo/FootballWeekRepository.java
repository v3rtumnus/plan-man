package at.v3rtumnus.planman.fitness.planning.repo;

import at.v3rtumnus.planman.fitness.planning.entity.FootballWeek;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FootballWeekRepository extends JpaRepository<FootballWeek, FootballWeek.Key> {

    List<FootballWeek> findByUserProfileId(String userProfileId);
}
