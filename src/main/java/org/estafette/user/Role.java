package org.estafette.user;

public enum Role {
    /** Prépare des publications et les soumet à validation. */
    COLLABORATOR("Collaborateur"),
    /** Valide (publie sur Facebook) ou refuse les publications ; gère les utilisateurs. */
    ADMIN("Administrateur");

    private final String label;

    Role(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
