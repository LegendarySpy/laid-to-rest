package dev.garon.laidtorest.compat;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LinearInterpolationHandler;
import net.minecraft.world.level.Level;

/** Hooks the corpse into client position interpolation, which differs between Minecraft versions. */
public abstract class CorpseEntityBase extends Entity {
    protected CorpseEntityBase(EntityType<?> type, Level level) {
        super(type, level);
    }

    @Override
    protected InterpolationHandler createInterpolationHandler() {
        return LinearInterpolationHandler.create(this, 3);
    }
}
