package client.sin30.modules;

public enum Category {
    COMBAT("Combat"), MOVEMENT("Movement"), PLAYER("Player"), RENDER("Render"),
    MISC("Misc"), GHOST("Ghost"), WORLD("World");
    public final String displayName;
    Category(String displayName) { this.displayName = displayName; }
    public static Category fromString(String name) {
        for (Category c : values()) if (c.displayName.equalsIgnoreCase(name)) return c;
        throw new IllegalArgumentException("Unknown category: " + name);
    }
}
