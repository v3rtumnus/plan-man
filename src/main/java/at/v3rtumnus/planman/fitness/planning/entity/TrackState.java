package at.v3rtumnus.planman.fitness.planning.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;

/** Current rung of a track without a template slot (push-up, pulldown, rotation). */
@Entity
@Table(name = "FITNESS_TRACK_STATE")
@IdClass(TrackState.Key.class)
@Getter
@Setter
public class TrackState {

    @Id
    private String userProfileId;

    @Id
    private String trackCode;

    private long exerciseId;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Key implements Serializable {
        private String userProfileId;
        private String trackCode;
    }
}
