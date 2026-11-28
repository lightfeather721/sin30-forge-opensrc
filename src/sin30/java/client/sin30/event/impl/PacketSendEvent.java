package client.sin30.event.impl;

import lombok.Generated;
import lombok.Getter;
import net.minecraft.network.protocol.Packet;
import client.sin30.event.Event;

public class PacketSendEvent
extends Event {
    @Getter
    private final Packet<?> packet;

    @Generated
    public PacketSendEvent(Packet<?> packet) {
        this.packet = packet;
    }
}
