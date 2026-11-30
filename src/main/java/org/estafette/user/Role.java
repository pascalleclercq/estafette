package org.estafette.user;

public enum Role {
    /** Drafts posts and submits them for review. */
    COLLABORATOR("Collaborateur"),
    /** Approves (publishes to Facebook) or rejects posts; manages users. */
    ADMIN("Administrateur");

    private final String label;

    Role(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
