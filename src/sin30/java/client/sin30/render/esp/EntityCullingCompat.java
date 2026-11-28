package client.sin30.render.esp;

import client.sin30.ClientBase;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

/** Optional EntityCulling API; target animation ticks must run even behind opaque blocks. */
public final class EntityCullingCompat {
    private static final Method[] ABSENT = new Method[0];
    private static final Map<Class<?>, Method[]> access = new HashMap<>();

    private EntityCullingCompat() { }

    public static void keepTicking(Object entity) {
        Method[] methods = access.computeIfAbsent(entity.getClass(), EntityCullingCompat::findAccess);
        if (methods.length == 0) return;
        try {
            // setCulled(false) also refreshes EntityCulling's short visibility timeout.
            methods[0].invoke(entity, false);
            methods[1].invoke(entity, false);
        } catch (ReflectiveOperationException error) {
            access.put(entity.getClass(), ABSENT);
            ClientBase.logger.warn("GlowESP could not retain EntityCulling target animation", error);
        }
    }

    private static Method[] findAccess(Class<?> type) {
        try {
            return new Method[]{type.getMethod("setCulled", boolean.class), type.getMethod("setOutOfCamera", boolean.class)};
        } catch (NoSuchMethodException absent) {
            return ABSENT;
        }
    }
}
