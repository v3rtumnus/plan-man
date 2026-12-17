package at.v3rtumnus.planman.fitness.planning.repo;

import at.v3rtumnus.planman.fitness.planning.entity.ScheduleSettings;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ScheduleSettingsRepository extends JpaRepository<ScheduleSettings, String> {

    List<ScheduleSettings> findByRemindersEnabledTrue();
}
