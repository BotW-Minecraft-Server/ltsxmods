package link.botwmcs.ltsxcore.api.chat;

import java.util.Objects;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * 用 replacement 替换源码的 [start, cursor) 区间，保留光标右侧文本。start 等于 cursor 时插入。
 * label 和 tooltip 仅用于展示，交给调用方后按只读组件使用，候选列表关闭前不得修改。
 */
public record ChatCandidate(int start, String replacement, Component label, @Nullable Component tooltip) {
    public ChatCandidate {
        Objects.requireNonNull(replacement);
        Objects.requireNonNull(label);
    }

    public ChatCandidate(int start, String replacement) {
        this(start, replacement, Component.literal(replacement), null);
    }
}
