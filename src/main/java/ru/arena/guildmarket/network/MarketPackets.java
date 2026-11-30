package ru.arena.guildmarket.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import java.util.UUID;

public final class MarketPackets {
    private MarketPackets() {}
    public static final UUID UNSOLICITED = new UUID(0, 0);
    // Versioned channels: v7 adds long-term event news to the view (0.4.0). 0.5.0 (elasticity)
    // changes no projected fields, so the channel stays v7.
    public record Request(String action, String item, int count, long value, long id, long revision, UUID token) implements CustomPayload {
        public static final Id<Request> ID = new Id<>(Identifier.of("guildmarket", "request_v7"));
        public static final PacketCodec<RegistryByteBuf, Request> CODEC = PacketCodec.of(
            (p, b) -> { b.writeString(p.action, 16); b.writeString(p.item, 128); b.writeVarInt(p.count); b.writeLong(p.value); b.writeLong(p.id); b.writeLong(p.revision); b.writeUuid(p.token); },
            b -> new Request(b.readString(16), b.readString(128), b.readVarInt(), b.readLong(), b.readLong(), b.readLong(), b.readUuid()));
        @Override public Id<? extends CustomPayload> getId() { return ID; }
    }
    public record Reply(String json, boolean open, UUID token) implements CustomPayload {
        public static final Id<Reply> ID = new Id<>(Identifier.of("guildmarket", "reply_v7"));
        public static final PacketCodec<RegistryByteBuf, Reply> CODEC = PacketCodec.of(
            (p, b) -> { b.writeString(p.json, 524288); b.writeBoolean(p.open); b.writeUuid(p.token); },
            b -> new Reply(b.readString(524288), b.readBoolean(), b.readUuid()));
        @Override public Id<? extends CustomPayload> getId() { return ID; }
    }
}
