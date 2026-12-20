package at.v3rtumnus.planman.fitness.planning.repo;

import at.v3rtumnus.planman.fitness.planning.entity.SessionPlan;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SessionPlanRepository extends JpaRepository<SessionPlan, SessionPlan.Key> {
}
