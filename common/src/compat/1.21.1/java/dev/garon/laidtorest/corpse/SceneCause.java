package dev.garon.laidtorest.corpse;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;

/** The visual death scene a corpse tells. Chosen from damage type keys and tags, never from message text. */
public enum SceneCause {
    GENERIC,
    LAVA,
    FIRE,
    DROWNING,
    FALL,
    EXPLOSION,
    LIGHTNING,
    PROJECTILE,
    COBWEB,
    FREEZING,
    SUFFOCATION,
    VOID,
    POISON,
    MELEE,
    PRICKED,
    STARVED,
    STING,
    SONIC,
    WITHERED,
    CRUSHED,
    IMPALED,
    TRIDENT,
    MACE;

    private static final List<Mapping> MAPPINGS = new ArrayList<>();

    private record Mapping(Predicate<DamageSource> test, SceneCause cause) {
    }

    static {
        // Registered first so every more specific scene (spiders, projectiles, ...) is checked before it.
        register(s -> s.is(DamageTypes.MOB_ATTACK) || s.is(DamageTypes.MOB_ATTACK_NO_AGGRO) || s.is(DamageTypes.PLAYER_ATTACK)
            || s.is(DamageTypes.THORNS), MELEE);
        register(s -> s.is(DamageTypes.CACTUS) || s.is(DamageTypes.SWEET_BERRY_BUSH), PRICKED);
        register(s -> s.is(DamageTypes.STARVE), STARVED);
        register(s -> s.is(DamageTypes.STING), STING);
        register(s -> s.is(DamageTypes.MAGIC) || s.is(DamageTypes.INDIRECT_MAGIC) || s.is(DamageTypes.DRAGON_BREATH), POISON);
        register(s -> s.is(DamageTypes.WITHER) || s.is(DamageTypes.WITHER_SKULL), WITHERED);
        register(s -> s.is(DamageTypes.SONIC_BOOM), SONIC);
        register(s -> s.is(DamageTypes.FALLING_ANVIL) || s.is(DamageTypes.FALLING_BLOCK), CRUSHED);
        register(s -> s.is(DamageTypes.FALLING_STALACTITE) || s.is(DamageTypes.STALAGMITE), IMPALED);
        register(s -> s.getWeaponItem() != null && s.getWeaponItem().is(net.minecraft.world.item.Items.MACE), MACE);
        register(s -> s.is(DamageTypes.LAVA), LAVA);
        register(s -> s.is(DamageTypeTags.IS_FIRE), FIRE);
        register(s -> s.is(DamageTypeTags.IS_DROWNING), DROWNING);
        register(s -> s.is(DamageTypeTags.IS_LIGHTNING), LIGHTNING);
        register(s -> s.is(DamageTypeTags.IS_EXPLOSION), EXPLOSION);
        register(s -> s.is(DamageTypeTags.IS_FREEZING), FREEZING);
        register(s -> s.is(DamageTypes.FELL_OUT_OF_WORLD) || s.is(DamageTypes.OUTSIDE_BORDER), VOID);
        register(s -> s.is(DamageTypes.IN_WALL) || s.is(DamageTypes.CRAMMING), SUFFOCATION);
        register(s -> s.is(DamageTypeTags.IS_PROJECTILE), PROJECTILE);
        register(s -> s.getEntity() != null
            && (s.getEntity().getType() == EntityType.SPIDER || s.getEntity().getType() == EntityType.CAVE_SPIDER), COBWEB);
        register(s -> s.is(DamageTypeTags.IS_FALL) || s.is(DamageTypes.FLY_INTO_WALL), FALL);
        // Tridents count as projectiles; check them before the generic projectile scene.
        register(s -> s.is(DamageTypes.TRIDENT), TRIDENT);
    }

    /** Maps more damage sources to a scene; later registrations are checked first, so mods can override. */
    public static synchronized void register(Predicate<DamageSource> test, SceneCause cause) {
        MAPPINGS.add(0, new Mapping(test, cause));
    }

    public static synchronized SceneCause of(DamageSource source) {
        for (Mapping m : MAPPINGS) {
            if (m.test.test(source)) {
                return m.cause;
            }
        }
        return GENERIC;
    }

    public static SceneCause byId(int id) {
        SceneCause[] all = values();
        return id >= 0 && id < all.length ? all[id] : GENERIC;
    }
}
