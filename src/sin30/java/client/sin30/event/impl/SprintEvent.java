package client.sin30.event.impl;

import client.sin30.event.EventMarker;

public class SprintEvent implements EventMarker {
    private boolean sprint;
    private Source source;

    public SprintEvent() {
        this(true, Source.INPUT);
    }

    public SprintEvent(boolean sprint, Source source) {
        this.sprint = sprint;
        this.source = source;
    }

    public boolean isSprint() {
        return this.sprint;
    }

    public void setSprint(boolean sprint) {
        this.sprint = sprint;
    }

    public Source getSource() {
        return this.source;
    }

    public void setSource(Source source) {
        this.source = source;
    }

    public enum Source {
        INPUT
    }
}
