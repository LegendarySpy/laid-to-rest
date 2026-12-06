package dev.garon.laidtorest.mixin;

import dev.garon.laidtorest.interop.OtherBodies;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityType.class)
public abstract class EntityTypeMixin {
    @Inject(method = "create(Lnet/minecraft/nbt/CompoundTag;Lnet/minecraft/world/level/Level;)Ljava/util/Optional;", at = @At("HEAD"))
    private static void laidtorest$readRemovedCorpse(CompoundTag tag, Level level, CallbackInfoReturnable<Optional<Entity>> cir) {
        OtherBodies.onSavedEntity(level, tag);
    }
}
