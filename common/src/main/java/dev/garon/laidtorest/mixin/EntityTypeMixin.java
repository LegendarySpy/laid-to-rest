package dev.garon.laidtorest.mixin;

import dev.garon.laidtorest.interop.OtherBodies;
import java.util.Optional;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnRequest;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityType.class)
public abstract class EntityTypeMixin {
    @Inject(method = "create(Lnet/minecraft/world/level/storage/ValueInput;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/EntitySpawnRequest;)Ljava/util/Optional;", at = @At("HEAD"))
    private static void laidtorest$readRemovedCorpse(ValueInput input, Level level, EntitySpawnRequest request, CallbackInfoReturnable<Optional<Entity>> cir) {
        OtherBodies.onSavedEntity(level, input);
    }
}
