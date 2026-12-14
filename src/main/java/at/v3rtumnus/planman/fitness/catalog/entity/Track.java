package at.v3rtumnus.planman.fitness.catalog.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** One progression line of a movement, easy → hard (§ 4.6.2). */
@Entity
@Table(name = "FITNESS_TRACK")
@Getter
@Setter
public class Track {

    @Id
    private String code;

    /** Display group: Knie, Hüfte, Drücken, … */
    private String movement;

    private String labelDe;

    private int sort;
}
