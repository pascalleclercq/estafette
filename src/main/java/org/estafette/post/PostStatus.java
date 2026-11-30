package org.estafette.post;

public enum PostStatus {
    DRAFT("Brouillon"),
    SUBMITTED("En attente de validation"),
    REJECTED("À retravailler"),
    /** Validée par un administrateur, publication automatique à {@code scheduledAt}. */
    SCHEDULED("Programmée"),
    PUBLISHED("Publiée"),
    /** Validée par un administrateur mais Facebook a renvoyé une erreur : on peut réessayer. */
    FAILED("Échec de publication");

    private final String label;

    PostStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
