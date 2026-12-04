package dev.garon.laidtorest.compat;

import dev.garon.laidtorest.client.CorpseRenderState;
import dev.garon.laidtorest.corpse.CorpseEntity;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.phys.AABB;

/** Overrides the culling box hook, whose signature differs between Minecraft versions. */
public abstract class CorpseRendererBase extends EntityRenderer<CorpseEntity, CorpseRenderState> {
    protected CorpseRendererBase(EntityRendererProvider.Context context) {
        super(context);
    }

    protected abstract AABB cullingBox(CorpseEntity entity, float partialTicks);

    @Override
    protected AABB getBoundingBoxForCulling(CorpseEntity entity, float partialTicks) {
        return cullingBox(entity, partialTicks);
    }
}
