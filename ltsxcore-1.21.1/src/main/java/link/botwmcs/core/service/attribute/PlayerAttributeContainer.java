package link.botwmcs.core.service.attribute;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import com.mojang.logging.LogUtils;
import link.botwmcs.core.api.attribute.AttributeModifier;
import link.botwmcs.core.api.attribute.AttributeOperation;
import link.botwmcs.core.data.CoreData;
import link.botwmcs.core.util.CoreKeys;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

/**
 * Per-player LTSX attribute state, persisted under the core player persistent root. Loading keeps
 * unknown attribute entries, unknown per-entry fields and unparsable modifiers so nothing is lost
 * by an older jar; a higher {@code schema_version} refuses writes.
 */
public final class PlayerAttributeContainer {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final String KEY = "attributes";
    public static final int SUPPORTED_SCHEMA_VERSION = 1;

    private final CompoundTag original;
    private final boolean supportedSchema;
    private boolean schemaWarned;
    private final Map<ResourceLocation, Entry> entries = new HashMap<>();

    public PlayerAttributeContainer(CompoundTag tag) {
        this.original = tag.copy();
        int version = tag.contains("schema_version", Tag.TAG_INT)
                ? tag.getInt("schema_version")
                : SUPPORTED_SCHEMA_VERSION;
        this.supportedSchema = version <= SUPPORTED_SCHEMA_VERSION;
        for (String key : tag.getAllKeys()) {
            if (key.equals("schema_version") || !tag.contains(key, Tag.TAG_COMPOUND)) {
                continue;
            }
            ResourceLocation id = ResourceLocation.tryParse(key);
            if (id == null) {
                continue;
            }
            entries.put(id, new Entry(tag.getCompound(key)));
        }
    }

    public static PlayerAttributeContainer load(ServerPlayer player) {
        return new PlayerAttributeContainer(CoreData.getPlayerTag(player, KEY));
    }

    public boolean isSupportedSchema() {
        return supportedSchema;
    }

    public Entry entry(ResourceLocation id) {
        return entries.computeIfAbsent(id, ignored -> new Entry());
    }

    /** Returns the entry or null when the player never touched this attribute. */
    public Entry get(ResourceLocation id) {
        return entries.get(id);
    }

    public Map<ResourceLocation, Entry> entries() {
        return entries;
    }

    public void writeBack(ServerPlayer player) {
        if (!supportedSchema) {
            if (!schemaWarned) {
                schemaWarned = true;
                LOGGER.warn("{}Refusing attribute writes for '{}' (playerData schema_version {} is newer than supported {}).",
                        CoreKeys.LOG_PREFIX, player.getGameProfile().getName(), original.getInt("schema_version"),
                        SUPPORTED_SCHEMA_VERSION);
            }
            return;
        }
        CoreData.putPlayerTag(player, KEY, save());
    }

    public CompoundTag save() {
        CompoundTag root = original.copy();
        root.putInt("schema_version", SUPPORTED_SCHEMA_VERSION);
        for (Map.Entry<ResourceLocation, Entry> item : entries.entrySet()) {
            String key = item.getKey().toString();
            CompoundTag record = root.contains(key, Tag.TAG_COMPOUND)
                    ? root.getCompound(key).copy()
                    : new CompoundTag();
            item.getValue().save(record);
            root.put(key, record);
        }
        return root;
    }

    public static final class Entry {
        public boolean unlocked;
        public double value;
        public final Map<String, AttributeModifier> modifiers = new LinkedHashMap<>();
        private final ListTag originalModifiers = new ListTag();
        private final Set<String> recognizedModifierSources = new HashSet<>();

        public Entry() {
        }

        Entry(CompoundTag record) {
            this.originalModifiers.addAll(record.getList("modifiers", Tag.TAG_COMPOUND));
            this.unlocked = record.getBoolean("unlocked");
            this.value = record.getDouble("value");
            for (int i = 0; i < originalModifiers.size(); i++) {
                CompoundTag tag = originalModifiers.getCompound(i);
                String source = tag.contains("source") ? tag.getString("source") : "";
                double amount = tag.contains("amount") ? tag.getDouble("amount") : Double.NaN;
                AttributeOperation operation = parseOperation(tag);
                if (source.isBlank() || !Double.isFinite(amount) || operation == null) {
                    continue;
                }
                modifiers.put(source, new AttributeModifier(source, amount, operation));
                recognizedModifierSources.add(source);
            }
        }

        private static AttributeOperation parseOperation(CompoundTag tag) {
            String name = tag.contains("op") ? tag.getString("op") : AttributeOperation.ADD_VALUE.name();
            try {
                return AttributeOperation.valueOf(name);
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }

        public void save(CompoundTag record) {
            record.putBoolean("unlocked", unlocked);
            record.putDouble("value", value);
            ListTag out = originalModifiers.copy();
            for (int i = 0; i < out.size(); ) {
                CompoundTag tag = out.getCompound(i);
                if (recognizedModifierSources.contains(tag.getString("source"))) {
                    out.remove(i);
                } else {
                    i++;
                }
            }
            for (AttributeModifier modifier : modifiers.values()) {
                CompoundTag tag = new CompoundTag();
                tag.putString("source", modifier.sourceId());
                tag.putDouble("amount", modifier.amount());
                tag.putString("op", modifier.operation().name());
                out.add(tag);
            }
            record.put("modifiers", out);
        }
    }
}
