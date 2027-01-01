package dev.skinforge.gui;

import dev.skinforge.render.Appearance;
import dev.skinforge.render.PlayerAppearances;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.player.SkinTextures;
import org.jspecify.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** A turning 3D player that goes through the same renderer as players in the world. */
final class PlayerPreview {
    private static final Logger LOGGER = LoggerFactory.getLogger("SkinForge/Preview");
    private static final float DEGREES_PER_SECOND = 40.0F;
    private static final int FULL_LIGHT = 0xF000F0;

    private boolean broken;

    /**
     * @param body        the entity whose pose and held items are shown
     * @param vanillaSkin skin to use when the appearance does not bring its own, or null for the entity's skin
     */
    void draw(DrawContext context, int x1, int y1, int x2, int y2, AbstractClientPlayerEntity body,
              @Nullable Appearance appearance, @Nullable SkinTextures vanillaSkin) {
        if (broken) {
            return;
        }
        try {
            EntityRenderState state = PlayerAppearances.withPreview(appearance, () -> {
                EntityRenderer<? super AbstractClientPlayerEntity, ?> renderer =
                    MinecraftClient.getInstance().getEntityRenderDispatcher().getRenderer(body);
                return renderer.getAndUpdateRenderState(body, 1.0F);
            });
            if (!(state instanceof PlayerEntityRenderState player)) {
                return;
            }
            if (vanillaSkin != null && (appearance == null || appearance.skin() == null)) {
                player.skinTextures = vanillaSkin;
            }
            pose(player);

            float scale = appearance == null ? 1.0F : appearance.display().scale;
            float offset = appearance == null ? 0.0F : appearance.display().yOffset;
            // Shrink to fit large models, but show small ones small.
            float visibleHeight = Math.max(2.1F, 2.1F * scale);
            float size = Math.min((y2 - y1) / visibleHeight, (x2 - x1) / (1.1F * Math.max(1.0F, scale)));
            Vector3f translation = new Vector3f(0.0F, 0.95F * Math.max(1.0F, scale) + Math.max(-0.4F, Math.min(0.4F, offset * 0.5F)), 0.0F);
            context.addEntity(player, size, translation, new Quaternionf().rotateZ((float) Math.PI), null, x1, y1, x2, y2);
        } catch (RuntimeException e) {
            // Another mod may not expect a preview; the menu stays usable without it.
            broken = true;
            LOGGER.error("The preview was switched off", e);
        }
    }

    private static void pose(PlayerEntityRenderState state) {
        state.bodyYaw = (System.currentTimeMillis() % 36_000L) / 1000.0F * DEGREES_PER_SECOND % 360.0F;
        state.relativeHeadYaw = 0.0F;
        state.pitch = 0.0F;
        state.pose = EntityPose.STANDING;
        state.isInSneakingPose = false;
        state.sneaking = false;
        state.isSwimming = false;
        state.isGliding = false;
        state.usingRiptide = false;
        state.hasVehicle = false;
        state.leaningPitch = 0.0F;
        state.limbSwingAmplitude = 0.0F;
        state.deathTime = 0.0F;
        state.invisible = false;
        state.hurt = false;
        state.onFire = false;
        state.spectator = false;
        state.sleepingDirection = null;
        state.baseScale = 1.0F;
        state.light = FULL_LIGHT;
        state.outlineColor = 0;
        state.shadowPieces.clear();
        state.displayName = null;
        state.playerName = null;
    }
}
