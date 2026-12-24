package link.botwmcs.ltsxcore.client.api.accessory;

import com.mojang.blaze3d.vertex.PoseStack;
import link.botwmcs.ltsxcore.api.accessory.AccessorySlot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** 仅当前帧有效。佩戴者和姿态数据只供读取，矩阵已跟随挂点。 */
public record AccessoryRenderContext(LivingEntity entity, AccessorySlot slot, ItemStack stack,
                                     boolean active, AccessoryAnchor anchor, PoseStack pose,
                                     SubmitNodeCollector submit, int light, LivingEntityRenderState state,
                                     float limbAngle, float limbDistance) {
    public AccessoryRenderContext { stack = stack.copy(); }
    @Override public ItemStack stack() { return stack.copy(); }

    public void drawItem() {
        var item = new ItemStackRenderState();
        Minecraft.getInstance().getItemModelResolver().updateForLiving(item, stack, ItemDisplayContext.FIXED, entity);
        pose.pushPose();
        try {
            pose.scale(0.32F, -0.32F, -0.32F);
            item.submit(pose, submit, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
        } finally {
            pose.popPose();
        }
    }
}
