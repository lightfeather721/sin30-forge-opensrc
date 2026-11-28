package client.sin30.event.impl;

import lombok.Getter;
import lombok.Setter;
import lombok.Generated;
import client.sin30.event.EventMarker;

public class StrafeEvent
implements EventMarker {
    @Getter @Setter
    private float forward;
    @Getter @Setter
    private float strafe;
    @Getter @Setter
    private boolean sprinting;
    @Getter @Setter
    private boolean jumping;

    @Generated
    public StrafeEvent(float forward, float strafe, boolean sprinting) {
        this.forward = forward;
        this.strafe = strafe;
        this.sprinting = sprinting;
        this.jumping = sprinting;
    }
}
