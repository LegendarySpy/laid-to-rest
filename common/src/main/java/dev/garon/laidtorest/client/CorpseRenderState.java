package dev.garon.laidtorest.client;

import dev.garon.laidtorest.corpse.BodyEnvironment;
import dev.garon.laidtorest.corpse.BodyPose;
import dev.garon.laidtorest.corpse.SceneCause;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.item.component.ResolvableProfile;

/** Extends the humanoid state so vanilla armor and held-item rendering can be reused on the posed body. */
public class CorpseRenderState extends HumanoidRenderState {
    public ResolvableProfile profile = ResolvableProfile.Static.EMPTY;
    public BodyPose pose = BodyPose.BACK;
    public SceneCause cause = SceneCause.GENERIC;
    public BodyEnvironment environment = BodyEnvironment.GROUND;
    public float bodyYaw;
    public float damageYaw;
    public long seed;
    public long deathAge;
    public long environmentAge;
    public boolean skeleton;
    public float decay;
    public boolean marker;
    /** Face-down bodies: impact deaths and the drowned. */
    public boolean faceDown;
    public boolean slim;
    public float bob;
    public boolean scenes;
    public final boolean[] decalSupport = new boolean[25];
    public float decalOriginX;
    public float decalOriginZ;
    public float wetness;
    public boolean rolledHelmet;
    public int projectiles;
    public final ItemStackRenderState kelpItem = new ItemStackRenderState();
    public final ItemStackRenderState helmetItem = new ItemStackRenderState();
    public final ItemStackRenderState spikeItem = new ItemStackRenderState();
}
