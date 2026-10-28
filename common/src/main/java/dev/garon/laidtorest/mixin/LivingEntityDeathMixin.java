package dev.garon.laidtorest.mixin;

import dev.garon.laidtorest.death.DeathCapture;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Opens the capture window when death loot starts; totems and cancelled deaths never reach this point. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityDeathMixin {
    @Inject(method = "dropAllDeathLoot", at = @At("HEAD"))
    private void laidtorest$beginCapture(ServerLevel level, DamageSource source, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer player) {
            DeathCapture.begin(player, source);
        }
    }

    @Inject(method = "dropAllDeathLoot", at = @At("RETURN"))
    private void laidtorest$endCapture(ServerLevel level, DamageSource source, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer player) {
            DeathCapture.end(player);
        }
    }
}
