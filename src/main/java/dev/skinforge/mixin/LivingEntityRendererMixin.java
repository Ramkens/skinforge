package dev.skinforge.mixin;

import dev.skinforge.model.LoadedAsset;
import dev.skinforge.model.ModelRenderer;
import dev.skinforge.render.Appearance;
import dev.skinforge.render.PlayerAppearances;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.model.EntityModel;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * PlayerEntityRenderer inherits its render method from here, so the body itself is replaced at this
 * level. Everything that is not a player with a custom model passes through untouched.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
    @Shadow
    protected EntityModel<?> model;

    @Inject(
        method = "render(Lnet/minecraft/client/render/entity/state/LivingEntityRenderState;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;Lnet/minecraft/client/render/state/CameraRenderState;)V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/render/entity/LivingEntityRenderer;getRenderLayer(Lnet/minecraft/client/render/entity/state/LivingEntityRenderState;ZZZ)Lnet/minecraft/client/render/RenderLayer;"
        )
    )
    private void skinforge$renderCustomModel(LivingEntityRenderState state, MatrixStack matrices, OrderedRenderCommandQueue queue,
                                             CameraRenderState camera, CallbackInfo info) {
        LoadedAsset.Model custom = skinforge$customModel(state);
        if (custom == null || state.invisible && state.invisibleToPlayer) {
            return;
        }
        PlayerEntityRenderState player = (PlayerEntityRenderState) state;
        PlayerEntityModel pose = (PlayerEntityModel) (Object) this.model;
        pose.setAngles(player);
        // Invisible teammates are drawn see-through, as in vanilla.
        int color = state.invisible ? 0x26FFFFFF : 0xFFFFFFFF;
        ModelRenderer.submit(custom, pose, player.getData(PlayerAppearances.PHYSICS), player.skinTextures.body().texturePath(),
            matrices, queue, state.light, LivingEntityRenderer.getOverlay(state, 0.0F), color);
    }

    /** Without a render layer vanilla skips the body but still draws held items and other features. */
    @Inject(method = "getRenderLayer", at = @At("HEAD"), cancellable = true)
    private void skinforge$hideVanillaBody(LivingEntityRenderState state, boolean showBody, boolean translucent, boolean showOutline,
                                           CallbackInfoReturnable<RenderLayer> info) {
        if (skinforge$customModel(state) != null) {
            info.setReturnValue(null);
        }
    }

    @Unique
    private LoadedAsset.Model skinforge$customModel(LivingEntityRenderState state) {
        if (state instanceof PlayerEntityRenderState && (Object) this.model instanceof PlayerEntityModel) {
            Appearance appearance = state.getData(PlayerAppearances.APPEARANCE);
            return appearance == null ? null : appearance.model();
        }
        return null;
    }
}
