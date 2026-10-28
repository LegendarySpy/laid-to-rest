package dev.garon.laidtorest.corpse;

/** Authored base poses. Variation within a pose comes from the corpse seed. */
public enum BodyPose {
    BACK,
    IMPACT,
    FLOAT,
    CURLED,
    COMPACT;

    public static BodyPose byId(int id) {
        BodyPose[] all = values();
        return id >= 0 && id < all.length ? all[id] : BACK;
    }

    public static BodyPose forDeath(SceneCause cause, boolean inFluid, boolean tightSpace, long seed) {
        if (tightSpace || cause == SceneCause.SUFFOCATION) {
            return COMPACT;
        }
        if (inFluid || cause == SceneCause.DROWNING) {
            return FLOAT;
        }
        return switch (cause) {
            case FALL -> IMPACT;
            case FREEZING, STARVED -> CURLED;
            default -> BACK;
        };
    }
}
