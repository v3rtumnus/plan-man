package at.v3rtumnus.planman.fitness.catalog.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** An exercise image; the file is {@code <sha256>.<ext>} on the media volume. */
@Entity
@Table(name = "FITNESS_MEDIA")
@Getter
@Setter
public class Media {

    @Id
    private String id;

    private String sha256;

    private String contentType;

    private Integer width;

    private Integer height;

    private String fileName;

    @Enumerated(EnumType.STRING)
    private MediaSource source;

    private String sourceRef;

    private String license;

    private String author;

    private String sourceUrl;

    private LocalDateTime createdAt;

    /** Served by MediaController, cached forever (content-addressed). */
    public String url() {
        return "/media/fitness/" + fileName;
    }
}
