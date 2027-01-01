package dev.skinforge.render;

import dev.skinforge.SkinForgeClient;
import dev.skinforge.config.OverrideResolver;
import dev.skinforge.model.LoadedAsset;
import dev.skinforge.model.ModelPhysics;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.entity.player.PlayerSkinType;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.util.AssetInfo;
import net.minecraft.util.math.MathHelper;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/** The bridge between the mixins and the rest of the mod. Used on the render thread only. */
public final class PlayerAppearances {
    public static final RenderStateDataKey<Appearance> APPEARANCE = RenderStateDataKey.create(() -> "skinforge:appearance");
    public static final RenderStateDataKey<ModelPhysics> PHYSICS = RenderStateDataKey.create(() -> "skinforge:physics");
    private static final long PHYSICS_TIMEOUT_NANOS = 10_000_000_000L;

    private static final class Tracked {
        private final ModelPhysics physics;
        private long lastNanos;

        private Tracked(ModelPhysics physics, long now) {
            this.physics = physics;
            this.lastNanos = now;
        }
    }

    private static final Map<UUID, Tracked> PHYSICS_BY_PLAYER = new HashMap<>();
    private static boolean enabled = true;
    private static boolean previewing;
    private static @Nullable Appearance previewAppearance;
    private static @Nullable Tracked previewPhysics;

    private PlayerAppearances() {
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    /** What applies to this entity, or null for the vanilla look. */
    public static @Nullable Appearance of(AbstractClientPlayerEntity player) {
        if (previewing) {
            return previewAppearance;
        }
        return of(player.getUuid(), player.getGameProfile().name());
    }

    public static @Nullable Appearance of(UUID uuid, String name) {
        SkinForgeClient mod = SkinForgeClient.get();
        if (!enabled || mod == null) {
            return null;
        }
        OverrideResolver.Result result = OverrideResolver.resolve(
            mod.config().server(), mod.config().friends(), uuid, name, mod.selfUuid());
        if (result.assignment() == null) {
            return null;
        }
        LoadedAsset asset = mod.models().get(result.assignment().asset);
        return asset == null ? null : new Appearance(result.source(), result.assignment(), asset);
    }

    public static SkinTextures replaceSkin(AbstractClientPlayerEntity player, SkinTextures original) {
        Appearance appearance = of(player);
        LoadedAsset.Skin skin = appearance == null ? null : appearance.skin();
        if (skin == null) {
            return original;
        }
        return new SkinTextures(new AssetInfo.TextureAssetInfo(skin.texture(), skin.texture()), original.cape(), original.elytra(),
            skin.slim() ? PlayerSkinType.SLIM : PlayerSkinType.WIDE, original.secure());
    }

    /** Runs an action while every player entity looks like the given appearance (null = vanilla). */
    public static <T> T withPreview(@Nullable Appearance appearance, Supplier<T> action) {
        previewing = true;
        previewAppearance = appearance;
        try {
            return action.get();
        } finally {
            previewing = false;
            previewAppearance = null;
        }
    }

    public static ModelPhysics updatePhysics(AbstractClientPlayerEntity player, LoadedAsset.Model asset) {
        long now = System.nanoTime();
        Tracked tracked = previewing ? previewPhysics : PHYSICS_BY_PLAYER.get(player.getUuid());
        if (tracked == null || tracked.physics.model() != asset.model()) {
            tracked = new Tracked(new ModelPhysics(asset.model()), now);
            if (previewing) {
                previewPhysics = tracked;
            } else {
                PHYSICS_BY_PLAYER.put(player.getUuid(), tracked);
            }
        }
        float seconds = (now - tracked.lastNanos) / 1.0E9F;
        tracked.lastNanos = now;
        if (previewing || !MinecraftClient.getInstance().isPaused()) {
            tracked.physics.update(previewing ? ModelPhysics.Motion.NONE : motion(player), seconds);
        }
        return tracked.physics;
    }

    /** Last known swing state, for the first-person arm. */
    public static @Nullable ModelPhysics currentPhysics(UUID uuid, LoadedAsset.Model asset) {
        Tracked tracked = PHYSICS_BY_PLAYER.get(uuid);
        return tracked != null && tracked.physics.model() == asset.model() ? tracked.physics : null;
    }

    private static ModelPhysics.Motion motion(AbstractClientPlayerEntity player) {
        // Position deltas also work for remote players, whose velocity is not synchronised.
        double dx = player.getX() - player.lastX;
        double dy = player.getY() - player.lastY;
        double dz = player.getZ() - player.lastZ;
        float yaw = player.bodyYaw * MathHelper.RADIANS_PER_DEGREE;
        double sin = Math.sin(yaw);
        double cos = Math.cos(yaw);
        float forward = (float) (-sin * dx + cos * dz);
        float sideways = (float) (cos * dx + sin * dz);
        float yawRate = MathHelper.wrapDegrees(player.bodyYaw - player.lastBodyYaw) * 20.0F;
        return new ModelPhysics.Motion(forward, sideways, (float) dy, yawRate);
    }

    /** Called once per second. */
    public static void dropStalePhysics() {
        long now = System.nanoTime();
        PHYSICS_BY_PLAYER.values().removeIf(tracked -> now - tracked.lastNanos > PHYSICS_TIMEOUT_NANOS);
    }

    public static void clear() {
        PHYSICS_BY_PLAYER.clear();
        previewPhysics = null;
    }
}
