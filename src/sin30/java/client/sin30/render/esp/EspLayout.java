package client.sin30.render.esp;

import client.sin30.modules.impl.render.GlowESP;
import java.util.ArrayList;
import java.util.List;

/** Shared by the in-world labels and the drag editor; zones follow Sin30's 0/1/2/3 order. */
public final class EspLayout {
    public static final int TOP = 0, LEFT = 1, RIGHT = 2, BOTTOM = 3;
    public record Bounds(float x, float y, float width, float height) {
        public float cx() { return x + width / 2; }
        public float cy() { return y + height / 2; }
        public boolean contains(double px, double py) { return px >= x && px <= x + width && py >= y && py <= y + height; }
    }
    public record Widget(boolean equipment, Bounds bounds, boolean vertical) { }
    private EspLayout() { }

    public static float unit(float projectedHeight, float scale) {
        return scale * Math.max(.6f, Math.min(1.1f, projectedHeight / 70));
    }
    public static List<Widget> arrange(GlowESP module, Bounds entity, float nameWidth, float nameHeight, int items, float unit) {
        List<Widget> result = new ArrayList<>();
        boolean names = module.names.getValue(), equipment = module.equipment.getValue() && items > 0;
        if (module.freeLayout.getValue()) {
            if (names) result.add(free(false, entity, nameWidth, nameHeight, module.nameFreeX.getValue().floatValue(), module.nameFreeY.getValue().floatValue()));
            if (equipment) result.add(free(true, entity, items * 22 * unit, 22 * unit, module.equipmentFreeX.getValue().floatValue(), module.equipmentFreeY.getValue().floatValue()));
            return result;
        }
        for (int zone = 0; zone < 4; zone++) {
            boolean n = names && module.nameZone.getValue().intValue() == zone;
            boolean e = equipment && module.equipmentZone.getValue().intValue() == zone;
            boolean vertical = zone == LEFT || zone == RIGHT;
            float ew = (vertical ? 22 : 22 * items) * unit, eh = (vertical ? 22 * items : 22) * unit;
            List<Boolean> order = new ArrayList<>();
            if (e && module.equipmentFirst.getValue()) order.add(true);
            if (n) order.add(false);
            if (e && !module.equipmentFirst.getValue()) order.add(true);
            float gap = 10 * unit, total = Math.max(0, order.size() - 1) * gap;
            for (boolean item : order) total += item ? eh : nameHeight;
            float y = zone == TOP ? entity.y - 12 * unit - total
                    : zone == BOTTOM ? entity.y + entity.height + 12 * unit : entity.cy() - total / 2;
            for (boolean item : order) {
                float w = item ? ew : nameWidth, h = item ? eh : nameHeight;
                float x = zone == LEFT ? entity.x - 12 * unit - w
                        : zone == RIGHT ? entity.x + entity.width + 12 * unit : entity.cx() - w / 2;
                result.add(new Widget(item, new Bounds(x, y, w, h), item && vertical));
                y += h + gap;
            }
        }
        return result;
    }
    private static Widget free(boolean equipment, Bounds entity, float width, float height, float x, float y) {
        return new Widget(equipment, new Bounds(entity.cx() + x * entity.height - width / 2,
                entity.cy() + y * entity.height - height / 2, width, height), false);
    }
    public static int zone(Bounds entity, float x, float y) {
        float dx = (x - entity.cx()) / Math.max(1, entity.width / 2), dy = (y - entity.cy()) / Math.max(1, entity.height / 2);
        return Math.abs(dx) > Math.abs(dy) ? dx < 0 ? LEFT : RIGHT : dy < 0 ? TOP : BOTTOM;
    }
}
