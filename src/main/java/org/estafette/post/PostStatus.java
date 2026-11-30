package org.estafette.post;

public enum PostStatus {
    DRAFT("Brouillon"),
    SUBMITTED("En attente de validation"),
    REJECTED("À retravailler"),
    /** Approved by an administrator, published automatically at {@code scheduledAt}. */
    SCHEDULED("Programmée"),
    PUBLISHED("Publiée"),
    /** Approved by an administrator but Facebook returned an error: can be retried. */
    FAILED("Échec de publication");

    private final String label;

    PostStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
