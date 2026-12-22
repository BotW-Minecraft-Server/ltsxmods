package link.botwmcs.ltsxcore.mixin;

import net.minecraft.resources.Identifier;
import net.minecraft.world.level.storage.SavedDataStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.nio.file.Path;

/** 原版 get 在文件缺失和读取失败时均返回 null。只用原版解析的路径核实缺失。 */
@Mixin(SavedDataStorage.class)
public interface SavedDataStorageAccessor {
    @Invoker("getDataFile")
    Path ltsxcore$dataFile(Identifier id);
}
