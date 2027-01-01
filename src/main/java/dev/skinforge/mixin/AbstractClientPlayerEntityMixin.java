package dev.skinforge.mixin;

import dev.skinforge.render.PlayerAppearances;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.entity.player.SkinTextures;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Swaps the skin at its source. The game picks the slim or wide renderer and the first-person arm
 * texture from here, before the player renderer is involved.
 */
@Mixin(AbstractClientPlayerEntity.class)
public abstract class AbstractClientPlayerEntityMixin {
    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void skinforge$replaceSkin(CallbackInfoReturnable<SkinTextures> info) {
        SkinTextures original = info.getReturnValue();
        SkinTextures replaced = PlayerAppearances.replaceSkin((AbstractClientPlayerEntity) (Object) this, original);
        if (replaced != original) {
            info.setReturnValue(replaced);
        }
    }
}
