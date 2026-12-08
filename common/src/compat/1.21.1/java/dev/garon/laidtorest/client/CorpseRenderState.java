package dev.garon.laidtorest.client;

import dev.garon.laidtorest.corpse.BodyEnvironment;
import dev.garon.laidtorest.corpse.BodyPose;
import dev.garon.laidtorest.corpse.SceneCause;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.Level;

/** Everything the renderer reads from one body for one frame, copied out of the entity first. */
public class CorpseRenderState {
    public ResolvableProfile profile;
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
    public int lightCoords;
    public Level level;
    public ItemStack headEquipment = ItemStack.EMPTY;
    public ItemStack chestEquipment = ItemStack.EMPTY;
    public ItemStack legsEquipment = ItemStack.EMPTY;
    public ItemStack feetEquipment = ItemStack.EMPTY;
    public ItemStack rightHandItem = ItemStack.EMPTY;
    public ItemStack leftHandItem = ItemStack.EMPTY;
    public ItemStack kelpItem = ItemStack.EMPTY;
    public ItemStack helmetItem = ItemStack.EMPTY;
    public ItemStack spikeItem = ItemStack.EMPTY;
}
