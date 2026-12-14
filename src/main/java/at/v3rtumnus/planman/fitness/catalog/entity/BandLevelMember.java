package at.v3rtumnus.planman.fitness.catalog.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A band in a level: 1 strand = single, 2 = doubled. */
@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class BandLevelMember {

    @Column(name = "BAND_ID")
    private Long bandId;

    private int strands;
}
