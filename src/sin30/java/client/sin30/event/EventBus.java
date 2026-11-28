package client.sin30.event;

import java.lang.invoke.CallSite;
import java.lang.invoke.LambdaMetafactory;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Tick/render/packet event bus.
 *
 * <p>Handlers are bound to a generated {@link Handler} at registration time (LambdaMetafactory over
 * the raw {@code MethodHandle}) so the per-event path is a plain virtual call instead of
 * {@code Method.invoke}, which would otherwise be paid for every handler of every tick, motion,
 * frame and packet. When a handler cannot be bound (static method, inaccessible declaring class,
 * exotic signature) it silently falls back to reflective dispatch, so behaviour never changes.</p>
 */
public final class EventBus {
    private static final Logger LOGGER = LogManager.getLogger(EventBus.class);
    private final Map<Class<? extends EventMarker>, List<Listener>> listeners = new ConcurrentHashMap<>();

    @FunctionalInterface
    private interface Handler {
        void invoke(EventMarker event) throws Throwable;
    }

    private static final class Listener {
        private final Object owner;
        private final Method method;
        private final byte priority;
        private final Handler handler;

        private Listener(Object owner, Method method, byte priority, Handler handler) {
            this.owner = owner;
            this.method = method;
            this.priority = priority;
            this.handler = handler;
        }

        private void dispatch(EventMarker eventMarker) {
            try {
                if (this.handler != null) {
                    this.handler.invoke(eventMarker);
                } else {
                    this.method.invoke(this.owner, eventMarker);
                }
            } catch (InvocationTargetException e) {
                LOGGER.error("invocation target {} {} {}", this.owner, this.method, e);
                e.printStackTrace();
            } catch (Throwable e) {
                LOGGER.error("{} {}", this.owner, this.method);
                e.printStackTrace();
            }
        }
    }

    public void register(Object object) {
        for (Method method : object.getClass().getDeclaredMethods()) {
            if (!isValidListener(method)) continue;
            addListener(method, object);
        }
    }

    public void registerForClass(Object object, Class<? extends EventMarker> clazz) {
        for (Method method : object.getClass().getDeclaredMethods()) {
            if (!isListenerForClass(method, clazz)) continue;
            addListener(method, object);
        }
    }

    public void unregister(Object object) {
        for (Map.Entry<Class<? extends EventMarker>, List<Listener>> entry : this.listeners.entrySet()) {
            entry.getValue().removeIf(listener -> listener.owner.equals(object));
        }
    }

    public void unregisterForClass(Object object, Class<? extends EventMarker> clazz) {
        List<Listener> list = this.listeners.get(clazz);
        if (list != null) {
            list.removeIf(listener -> listener.owner.equals(object));
        }
    }

    private void addListener(Method method, Object object) {
        @SuppressWarnings("unchecked")
        Class<? extends EventMarker> clazz = (Class<? extends EventMarker>) method.getParameterTypes()[0];
        byte priority = method.getAnnotation(EventTarget.class).value();
        if (!method.isAccessible()) {
            method.setAccessible(true);
        }
        List<Listener> list = this.listeners.computeIfAbsent(clazz, key -> new CopyOnWriteArrayList<>());
        for (Listener existing : list) {
            if (existing.method.equals(method) && existing.owner.equals(object)) {
                return;
            }
        }
        CopyOnWriteArrayList<Listener> sorted = new CopyOnWriteArrayList<>(list);
        sorted.add(new Listener(object, method, priority, bindHandler(method, object)));
        sorted.sort((left, right) -> Byte.compare(left.priority, right.priority));
        this.listeners.put(clazz, sorted);
    }

    /**
     * Binds {@code method} to a single virtual call. Returns {@code null} when the JVM refuses the
     * binding; the caller then keeps using reflection for that handler.
     */
    private static Handler bindHandler(Method method, Object owner) {
        if (Modifier.isStatic(method.getModifiers()) || !Modifier.isPublic(method.getDeclaringClass().getModifiers())) {
            return null;
        }
        try {
            MethodHandles.Lookup lookup = MethodHandles.privateLookupIn(method.getDeclaringClass(), MethodHandles.lookup());
            MethodHandle target = lookup.unreflect(method);
            CallSite site = LambdaMetafactory.metafactory(
                    lookup,
                    "invoke",
                    MethodType.methodType(Handler.class, method.getDeclaringClass()),
                    MethodType.methodType(void.class, EventMarker.class),
                    target,
                    MethodType.methodType(void.class, method.getParameterTypes()[0]));
            return (Handler) site.getTarget().invoke(owner);
        } catch (Throwable failure) {
            LOGGER.debug("event bus: reflective fallback for {}.{} ({})",
                    method.getDeclaringClass().getSimpleName(), method.getName(), failure.toString());
            return null;
        }
    }

    private static boolean isValidListener(Method method) {
        return method.getParameterTypes().length == 1 && method.isAnnotationPresent(EventTarget.class);
    }

    private static boolean isListenerForClass(Method method, Class<? extends EventMarker> clazz) {
        return isValidListener(method) && method.getParameterTypes()[0].equals(clazz);
    }

    public void callEventForClass(Class<? extends EventMarker> clazz) {
        this.listeners.remove(clazz);
    }

    public EventMarker call(EventMarker eventMarker) {
        List<Listener> list = this.listeners.get(eventMarker.getClass());
        if (list == null || list.isEmpty()) return eventMarker;
        if (eventMarker instanceof AbstractCancellable abstractCancellable) {
            for (int i = 0, size = list.size(); i < size; i++) {
                list.get(i).dispatch(eventMarker);
                if (abstractCancellable.isCancelled()) break;
            }
        } else {
            for (int i = 0, size = list.size(); i < size; i++) {
                list.get(i).dispatch(eventMarker);
            }
        }
        return eventMarker;
    }
}
