package dev.skinforge.mixin;

import dev.skinforge.SkinForgeClient;
import dev.skinforge.model.Anchor;
import dev.skinforge.model.LoadedAsset;
import dev.skinforge.model.ModelRenderer;
import dev.skinforge.render.Appearance;
import dev.skinforge.render.PlayerAppearances;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.PlayerLikeEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Attaches the chosen look to the render state and applies scale, offset and the first-person arm. */
@Mixin(PlayerEntityRenderer.class)
public abstract class PlayerEntityRendererMixin {
    @Inject(
        method = "updateRenderState(Lnet/minecraft/entity/PlayerLikeEntity;Lnet/minecraft/client/render/entity/state/PlayerEntityRenderState;F)V",
        at = @At("TAIL")
    )
    private void skinforge$attachAppearance(PlayerLikeEntity entity, PlayerEntityRenderState state, float tickProgress, CallbackInfo info) {
        Appearance appearance = entity instanceof AbstractClientPlayerEntity player ? PlayerAppearances.of(player) : null;
        state.setData(PlayerAppearances.APPEARANCE, appearance);
        state.setData(PlayerAppearances.PHYSICS, null);
        if (appearance == null) {
            return;
        }

        state.light = LightmapTextureManager.applyEmission(state.light, Math.round(appearance.display().glow * 15.0F));
        if (state.nameLabelPos != null) {
            Vec3d label = state.nameLabelPos;
            state.nameLabelPos = new Vec3d(label.x, label.y * appearance.display().scale + appearance.display().yOffset, label.z);
        }

        LoadedAsset.Model model = appearance.model();
        if (model != null) {
            if (model.model().hasPhysics()) {
                state.setData(PlayerAppearances.PHYSICS, PlayerAppearances.updatePhysics((AbstractClientPlayerEntity) entity, model));
            }
            if (SkinForgeClient.get().config().server().hideArmor) {
                state.equippedHeadStack = ItemStack.EMPTY;
                state.equippedChestStack = ItemStack.EMPTY;
                state.equippedLegsStack = ItemStack.EMPTY;
                state.equippedFeetStack = ItemStack.EMPTY;
                state.capeVisible = false;
            }
        }
    }

    @Inject(
        method = "scale(Lnet/minecraft/client/render/entity/state/PlayerEntityRenderState;Lnet/minecraft/client/util/math/MatrixStack;)V",
        at = @At("TAIL")
    )
    private void skinforge$scale(PlayerEntityRenderState state, MatrixStack matrices, CallbackInfo info) {
        Appearance appearance = state.getData(PlayerAppearances.APPEARANCE);
        if (appearance != null) {
            // The origin is at the feet here and Y points down. Undo vanilla's 0.9375 so the offset is in blocks.
            matrices.translate(0.0F, -appearance.display().yOffset / 0.9375F, 0.0F);
            float scale = appearance.display().scale;
            matrices.scale(scale, scale, scale);
        }
    }

    @Inject(method = "renderArm", at = @At("HEAD"), cancellable = true)
    private void skinforge$renderArm(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, Identifier skinTexture,
                                     ModelPart arm, boolean sleeveVisible, CallbackInfo info) {
        AbstractClientPlayerEntity player = MinecraftClient.getInstance().player;
        Appearance appearance = player == null ? null : PlayerAppearances.of(player);
        LoadedAsset.Model model = appearance == null ? null : appearance.model();
        if (model == null) {
            return;
        }
        PlayerEntityModel vanilla = ((PlayerEntityRenderer<?>) (Object) this).getModel();
        boolean right = arm == vanilla.rightArm;
        arm.resetTransform();
        arm.visible = true;
        arm.roll = right ? 0.1F : -0.1F;
        int armLight = LightmapTextureManager.applyEmission(light, Math.round(appearance.display().glow * 15.0F));
        if (ModelRenderer.submitArm(model, arm, right ? Anchor.RIGHT_ARM : Anchor.LEFT_ARM,
            PlayerAppearances.currentPhysics(player.getUuid(), model), skinTexture, matrices, queue, armLight)) {
            info.cancel();
        }
    }
}
