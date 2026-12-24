package link.botwmcs.ltsxcore.client.accessory;

import eu.pb4.trinkets.api.client.TrinketRendererRegistry;
import link.botwmcs.ltsxcore.accessory.TrinketsBridge;
import link.botwmcs.ltsxcore.client.api.accessory.AccessoryRenderContext;
import link.botwmcs.ltsxcore.client.api.accessory.AccessoryRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Item;
import org.slf4j.LoggerFactory;

import java.util.Objects;

public final class AccessoryRenderers {
    private AccessoryRenderers() {}

    public static void register(Item item, AccessoryRenderer renderer) {
        Objects.requireNonNull(renderer);
        if (!TrinketsBridge.registered(item) || TrinketRendererRegistry.hasRenderer(item)) {
            throw new IllegalArgumentException("Unknown accessory or duplicate renderer " + item);
        }
        var anchor = Objects.requireNonNull(renderer.anchor());
        var warned = new java.util.concurrent.atomic.AtomicBoolean();
        TrinketRendererRegistry.registerRenderer(item, (stack, ref, model, pose, submit, light, state, angle, distance) -> {
            var entity = ref.inventory().getAttachment().getEntity();
            if (entity.isRemoved() || entity.level() != Minecraft.getInstance().level || !ref.isValid()
                    || !ref.isVisible() || !stack.is(item) || !model.root().hasChild(anchor.part())) return;
            var slot = TrinketsBridge.position(ref.slotType().getId(), ref.index(), ref.cosmetic());
            if (slot == null) return;
            var part = model.root().getChild(anchor.part());
            if (!part.visible) return;
            pose.pushPose();
            try {
                model.root().translateAndRotate(pose);
                part.translateAndRotate(pose);
                switch (anchor) {
                    case HEAD -> pose.translate(0, -0.29, -0.28);
                    case BACK -> pose.translate(0, 0.35, 0.17);
                    default -> pose.translate(0, 0.35, -0.17);
                }
                renderer.render(new AccessoryRenderContext(entity, slot, stack, ref.canApplyEffects(), anchor,
                        pose, submit, light, state, angle, distance));
            } catch (RuntimeException error) {
                if (warned.compareAndSet(false, true)) {
                    LoggerFactory.getLogger("ltsxcore/accessory").warn("Render failed for {} ({})",
                            slot.id(), error.getClass().getName());
                }
            } finally {
                pose.popPose();
            }
        });
    }
}
