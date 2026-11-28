package client.sin30.gui.click;

/** A critically damped transition retains the last content during dismissal. */
final class CardTransition<T> {
    record Frame<T>(T content, float visibility) { }
    private static final double RESPONSE = 36;
    private Object session;
    private T content;
    private double value, velocity, target;
    private long updatedAt;
    private boolean started;

    Frame<T> sample(T next, Object nextSession, long now) {
        if (nextSession == null) { clear(); return null; }
        if (session != nextSession) { clear(); session = nextSession; }
        if (started) {
            double dt = Math.max(0, (now - updatedAt) / 1_000_000_000.0);
            double displacement = value - target;
            double c = velocity + RESPONSE * displacement;
            double decay = Math.exp(-RESPONSE * dt);
            value = target + (displacement + c * dt) * decay;
            velocity = (velocity - RESPONSE * c * dt) * decay;
            if (Math.abs(value - target) < .001 && Math.abs(velocity) < .05) {
                value = target; velocity = 0;
            }
        }
        updatedAt = now; started = true;
        target = next == null ? 0 : 1;
        if (next != null) content = next;
        if (target == 0 && value == 0) content = null;
        return content == null ? null : new Frame<>(content, (float)Math.max(0, Math.min(1, value)));
    }

    void clear() {
        session = null; content = null;
        value = velocity = target = 0; updatedAt = 0; started = false;
    }
}
