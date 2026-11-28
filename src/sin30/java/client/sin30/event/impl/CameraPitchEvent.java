package client.sin30.event.impl;

import lombok.Generated;
import client.sin30.event.EventMarker;

public class CameraPitchEvent
implements EventMarker {
    private float pitch;

    public float getPitch() {
        return this.pitch;
    }

    public void setPitch(float pitch) {
        this.pitch = pitch;
    }

    @Generated
    public CameraPitchEvent(float pitch) {
        this.pitch = pitch;
    }
}