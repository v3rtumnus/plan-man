package at.v3rtumnus.planman.fitness.catalog.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** A person's equipment: dumbbells (steps), bands (ladder) or a prop without load (chair, sofa, …). */
@Entity
@Table(name = "FITNESS_EQUIPMENT")
@Getter
@Setter
public class Equipment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String userProfileId;

    private String name;

    @Enumerated(EnumType.STRING)
    private EquipmentLoadModel loadModel;

    private boolean active = true;

    private String note;

    /** Bands only: JSON array of the three grip step labels. */
    private String gripLabelsDe;

    private int sort;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "FITNESS_EQUIPMENT_CAPABILITY", joinColumns = @JoinColumn(name = "EQUIPMENT_ID"))
    @Column(name = "CAPABILITY_CODE")
    private Set<String> capabilities = new HashSet<>();

    @OneToMany(mappedBy = "equipment", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("kg")
    private List<DumbbellStep> steps = new ArrayList<>();

    @OneToMany(mappedBy = "equipment", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sort")
    private List<Band> bands = new ArrayList<>();
}
