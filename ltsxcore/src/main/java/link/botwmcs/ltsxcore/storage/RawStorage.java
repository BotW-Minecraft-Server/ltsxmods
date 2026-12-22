package link.botwmcs.ltsxcore.storage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.Dynamic;
import link.botwmcs.ltsxcore.api.storage.PlayerDeathPolicy;
import link.botwmcs.ltsxcore.mixin.SavedDataStorageAccessor;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.EndTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.SavedDataStorage;
import org.jspecify.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.LinkOption;

/** 让宿主只持有未解释的 NBT。即使业务格式不可读，也能随其他字段原样保存。 */
final class RawStorage {
    private static final Codec<Tag> RAW = Codec.PASSTHROUGH.xmap(
            d -> d.getValue() instanceof Tag tag ? tag.copy() : d.convert(NbtOps.INSTANCE).getValue(),
            tag -> new Dynamic<>(NbtOps.INSTANCE, tag.copy()));

    private static final class Entry extends SavedData {
        final Tag raw;
        Entry(Tag raw) { this.raw = raw; }
    }

    private final Identifier id;
    final StorageScope scope;
    private final PlayerDeathPolicy death;
    private SavedDataType<Entry> saved;
    private AttachmentType<Tag> attachment;

    RawStorage(Identifier id, StorageScope scope, PlayerDeathPolicy death) {
        this.scope = scope;
        this.death = death;
        this.id = id.withPrefix("ltsx/" + scope.key + "/");
    }

    /** 仅在所有入口合法后登记一次。Fabric 对自定义 SavedData 支持空数据修复类型。 */
    void install() {
        if (scope == StorageScope.GLOBAL || scope == StorageScope.DIMENSION) {
            saved = new SavedDataType<>(id, () -> new Entry(removed()), RAW.xmap(Entry::new, e -> e.raw), null);
        } else {
            attachment = AttachmentRegistry.create(id, builder -> {
                builder.persistent(RAW);
                if (death == PlayerDeathPolicy.KEEP) builder.copyOnDeath();
            });
        }
    }

    // SavedData 没有移除文件的接口。仅此精确标记表示显式删除，空或损坏的记录不能算缺失。
    private static CompoundTag removed() {
        var tag = new CompoundTag();
        tag.putBoolean("removed", true);
        return tag;
    }

    private SavedDataStorage data(Object target) {
        return target instanceof MinecraftServer server ? server.getDataStorage()
                : ((ServerLevel) target).getDataStorage();
    }

    /** null 表示确认缺失，EndTag 表示宿主文件存在但读取失败。 */
    @Nullable Tag read(Object target) {
        if (attachment != null) return ((AttachmentTarget) target).getAttached(attachment);
        var host = data(target);
        var entry = host.get(saved);
        if (entry == null) {
            var path = ((SavedDataStorageAccessor) host).ltsxcore$dataFile(id);
            return Files.notExists(path, LinkOption.NOFOLLOW_LINKS) ? null : EndTag.INSTANCE;
        }
        return removed().equals(entry.raw) ? null : entry.raw;
    }

    void write(Object target, @Nullable Tag raw) {
        if (attachment != null) {
            var host = (AttachmentTarget) target;
            if (raw == null) host.removeAttached(attachment);
            else host.setAttached(attachment, raw);
        } else {
            data(target).set(saved, new Entry(raw == null ? removed() : raw));
        }
    }
}
