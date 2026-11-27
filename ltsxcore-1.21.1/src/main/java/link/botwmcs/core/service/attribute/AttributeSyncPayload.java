package link.botwmcs.core.service.attribute;

import java.util.ArrayList;
import java.util.List;
import link.botwmcs.core.net.CorePacketPayload;
import link.botwmcs.core.net.CorePayloadType;
import link.botwmcs.core.util.CoreIds;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

/**
 * Server-to-client attribute snapshot. FULL replaces the client cache, DELTA merges entries;
 * bounded per-packet entry counts keep individual core frames small.
 */
public record AttributeSyncPayload(boolean full, List<Entry> entries) implements CorePacketPayload {
    public static final int MAX_ENTRIES_PER_PACKET = 64;

    public record Entry(ResourceLocation id, boolean unlocked, double current, double max) {
    }

    public static final CorePayloadType<AttributeSyncPayload> TYPE =
            new CorePayloadType<>(CoreIds.id("attribute_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, AttributeSyncPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public AttributeSyncPayload decode(RegistryFriendlyByteBuf buf) {
            boolean full = buf.readBoolean();
            int count = buf.readVarInt();
            if (count < 0 || count > MAX_ENTRIES_PER_PACKET) {
                throw new IllegalStateException("Invalid attribute sync entry count: " + count);
            }
            List<Entry> entries = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                ResourceLocation id = buf.readResourceLocation();
                boolean unlocked = buf.readBoolean();
                entries.add(new Entry(id, unlocked, buf.readDouble(), buf.readDouble()));
            }
            return new AttributeSyncPayload(full, List.copyOf(entries));
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, AttributeSyncPayload value) {
            buf.writeBoolean(value.full());
            buf.writeVarInt(value.entries().size());
            for (Entry entry : value.entries()) {
                buf.writeResourceLocation(entry.id());
                buf.writeBoolean(entry.unlocked());
                buf.writeDouble(entry.current());
                buf.writeDouble(entry.max());
            }
        }
    };

    @Override
    public CorePayloadType<AttributeSyncPayload> type() {
        return TYPE;
    }

    public static List<AttributeSyncPayload> split(boolean full, List<Entry> entries) {
        List<AttributeSyncPayload> packets = new ArrayList<>();
        for (int from = 0; from < entries.size(); from += MAX_ENTRIES_PER_PACKET) {
            packets.add(new AttributeSyncPayload(full,
                    List.copyOf(entries.subList(from, Math.min(entries.size(), from + MAX_ENTRIES_PER_PACKET)))));
        }
        if (packets.isEmpty()) {
            packets.add(new AttributeSyncPayload(full, List.of()));
        }
        return packets;
    }
}
