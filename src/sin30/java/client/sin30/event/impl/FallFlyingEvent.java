package client.sin30.event.impl;

import lombok.*;
import client.sin30.event.EventMarker;

@Data
@AllArgsConstructor
public class FallFlyingEvent
implements EventMarker {
    @Getter @Setter
    private float pitch;
}