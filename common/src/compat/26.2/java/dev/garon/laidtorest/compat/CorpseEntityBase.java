package dev.garon.laidtorest.compat;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.level.Level;

/** Hooks the corpse into client position interpolation, which differs between Minecraft versions. */
@SuppressWarnings("this-escape")
public abstract class CorpseEntityBase extends Entity {
    private final InterpolationHandler interpolation = new InterpolationHandler(this, 3);

    protected CorpseEntityBase(EntityType<?> type, Level level) {
        super(type, level);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            interpolation.interpolate();
        }
    }

    @Override
    public InterpolationHandler getInterpolation() {
        return interpolation;
    }
}
