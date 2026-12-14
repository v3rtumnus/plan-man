package at.v3rtumnus.planman.fitness.catalog;

/** Published after a band's colour, name or value changed: figures showing bands are re-rendered. */
public record BandsChanged(String userProfileId) {
}
