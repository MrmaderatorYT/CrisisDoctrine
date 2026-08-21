package com.ccs.crisisdoctrine.model;

import java.util.Objects;

/** A local power-holder whose priorities make a region play differently. */
public final class RegionalFigure {
    public enum Role {
        GOVERNOR("regional_role_governor", "regional_role_governor_desc"),
        COMMANDER("regional_role_commander", "regional_role_commander_desc"),
        BROKER("regional_role_broker", "regional_role_broker_desc");

        private final String nameKey;
        private final String descriptionKey;
        Role(String nameKey, String descriptionKey) {
            this.nameKey = nameKey;
            this.descriptionKey = descriptionKey;
        }
        public String getNameKey() { return nameKey; }
        public String getDescriptionKey() { return descriptionKey; }
    }

    private final String name;
    private final Role role;

    public RegionalFigure(String name, Role role) {
        this.name = Objects.requireNonNull(name, "name");
        this.role = Objects.requireNonNull(role, "role");
    }
    public String getName() { return name; }
    public Role getRole() { return role; }
}
