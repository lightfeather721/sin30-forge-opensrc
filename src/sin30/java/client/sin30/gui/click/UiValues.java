package client.sin30.gui.click;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The value vocabulary used by the imported Sin30 widgets.  It is a small
 * adapter over sin30's Setting classes, so every row keeps the upstream
 * behaviour while values still save through sin30's configuration manager.
 */
enum Group { User, System }

class Value<T> {
    private final String name;
    private final Supplier<T> getter;
    private final Consumer<T> setter;
    private boolean available = true;
    private java.util.function.BooleanSupplier availability = () -> true;
    private Group group = Group.User;

    Value(String name, T value) {
        this(name, () -> value, ignored -> { });
    }

    Value(String name, Supplier<T> getter, Consumer<T> setter) {
        this.name = name;
        this.getter = getter;
        this.setter = setter;
    }

    String getName() { return name; }
    String getDisplayName() { return name; }
    T getValue() { return getter.get(); }
    void setValue(T value) { setter.accept(value); }
    boolean isAvailable() { return available && availability.getAsBoolean(); }
    void setAvailable(boolean value) { available = value; }
    void setAvailability(java.util.function.BooleanSupplier value) { availability = value; }
    Group getGroup() { return group; }
    void setGroup(Group value) { group = value == null ? Group.User : value; }
}

interface ModeContainer {
    List<Mode<?>> getModeHandlers();
}

class Mode<T> {
    private final List<Value<?>> values = new ArrayList<>();
    List<Value<?>> getValues() { return values; }
}

class BoolValue extends Value<Boolean> {
    BoolValue(String name, Boolean value) { super(name, value); }
    BoolValue(String name, Supplier<Boolean> getter, Consumer<Boolean> setter) { super(name, getter, setter); }
}

class KeyValue extends Value<Integer> {
    KeyValue(String name, Integer value) { super(name, value); }
    KeyValue(String name, Supplier<Integer> getter, Consumer<Integer> setter) { super(name, getter, setter); }
}

class ActionValue extends Value<Runnable> {
    ActionValue(String name, Runnable action) { super(name, action); }
    void run() { getValue().run(); }
}

class NumberValue extends Value<Double> {
    private final double min, max, inc;
    NumberValue(String name, double value, double min, double max, double inc) {
        super(name, value);
        this.min = min; this.max = max; this.inc = inc;
    }
    NumberValue(String name, Supplier<Double> getter, Consumer<Double> setter, double min, double max, double inc) {
        super(name, getter, setter);
        this.min = min; this.max = max; this.inc = inc;
    }
    double getMin() { return min; }
    double getMax() { return max; }
    double getInc() { return inc; }
    @Override void setValue(Double value) { super.setValue(Math.max(min, Math.min(max, value == null ? min : value))); }
}

class BoundsNumberValue extends Value<Double> {
    enum Representation { INT, MILLISECONDS, DOUBLE, DECIMAL }
    private final double min, max, inc;
    private double low, high;
    BoundsNumberValue(String name, double low, double high, double min, double max, double inc) {
        super(name, low);
        this.low = low; this.high = high; this.min = min; this.max = max; this.inc = inc;
    }
    double getMin() { return min; }
    double getMax() { return max; }
    double getInc() { return inc; }
    double getLow() { return low; }
    double getHigh() { return high; }
    void setLow(double value) { low = clamp(value); }
    void setHigh(double value) { high = clamp(value); }
    Representation getRepresentation() { return inc >= 1.0 ? Representation.INT : Representation.DECIMAL; }
    private double clamp(double value) { return Math.max(min, Math.min(max, value)); }
}

class ModeValue extends Value<String> {
    private final String[] modes;
    ModeValue(String name, String[] modes, String initial) { super(name, initial); this.modes = modes == null ? new String[0] : modes.clone(); }
    ModeValue(String name, Supplier<String> getter, Consumer<String> setter, String[] modes) { super(name, getter, setter); this.modes = modes == null ? new String[0] : modes.clone(); }
    String[] getAvailableModes() { return modes.clone(); }
    String getAvailableModeName() { return getValue(); }
    void setMode(String mode) { setValue(mode); }
    static String display(String mode) { return mode == null ? "-" : mode; }
}

class MultiBoolValue extends Value<List<BoolValue>> {
    final List<BoolValue> options = new ArrayList<>();
    MultiBoolValue(String name, List<BoolValue> options) { super(name, options); this.options.addAll(options); }
    void set(String option, boolean selected) {
        for (BoolValue value : options) if (value.getName().equals(option)) value.setValue(selected);
    }
}

class ColorValue extends Value<Integer> {
    private boolean rainbow;
    ColorValue(String name, int value) { super(name, value); }
    ColorValue(String name, Supplier<Integer> getter, Consumer<Integer> setter) { super(name, getter, setter); }
    int getColor() { return getValue() == null ? 0xFFFFFFFF : getValue(); }
    int getRawColor() { return getColor(); }
    int color() { return getColor(); }
    void setColor(int value) { setValue(value); }
    boolean isRainbowAllowed() { return true; }
    boolean isRainbow() { return rainbow; }
    void setRainbow(boolean value) { rainbow = value; }
    Color awt() { return new Color(getColor(), true); }
}

class TextValue extends Value<String> {
    TextValue(String name, String value) { super(name, value); }
    TextValue(String name, Supplier<String> getter, Consumer<String> setter) { super(name, getter, setter); }
}

class SlotValue extends Value<String> {
    static final int SLOT_COUNT = 9;
    private String offhand = "None";
    private final String[] roles = new String[SLOT_COUNT];
    SlotValue(String name) { super(name, "None"); }
    String getOffhand() { return offhand; }
    String[] getOffhandRoles() { return new String[]{"None", "Pearl", "Utility"}; }
    String[] getSelectableRoles() { return new String[]{"None", "Sword", "Pickaxe", "Blocks", "Food", "Pearl"}; }
    String getRole(int slot) { return slot >= 0 && slot < roles.length && roles[slot] != null ? roles[slot] : "None"; }
    void setRole(int slot, String role) { if (slot >= 0 && slot < roles.length) roles[slot] = role; }
    void setOffhand(String role) { offhand = role; }
    boolean isRole(int slot, String role) { return role.equalsIgnoreCase(getRole(slot)); }
    boolean isOffhand(String role) { return role.equalsIgnoreCase(offhand); }
    int configuredSlots() { int count = 0; for (String role : roles) if (role != null && !role.equalsIgnoreCase("None")) count++; return count; }
}

class GroupValue extends Value<List<Value<?>>> {
    GroupValue(String name, List<Value<?>> values) { super(name, values); }
}
