package client.sin30.event.impl;

import lombok.AllArgsConstructor;
import lombok.Data;
import client.sin30.event.EventMarker;

@Data
@AllArgsConstructor
public class JumpMarkerEvent
implements EventMarker {
    private float yaw;
}