package link.botwmcs.ltsxcore.client.mixin;

import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ChatComponent.class)
public interface ChatComponentAccess {
    @Invoker("logChatMessage")
    void ltsxcore$logChatMessage(GuiMessage message);

    @Invoker("createDeletedMarker")
    static GuiMessage deletedMarker(GuiMessage message) { throw new AssertionError(); }

    @Accessor("QUEUE_EXPAND_TEXT_STYLE")
    static Style queueStyle() { throw new AssertionError(); }

    @Accessor("RESTRICTED_CHAT_MESSAGE")
    static Component restricted() { throw new AssertionError(); }

    @Accessor("RESTRICTED_CHAT_MESSAGE_WITH_HOVER")
    static Component restrictedWithHover() { throw new AssertionError(); }
}
