package dev.garon.laidtorest.corpse;

/** Where the body currently rests. Drives movement, and the scene's time-evolving effects. */
public enum BodyEnvironment {
    GROUND,
    FALLING,
    WATER,
    LAVA,
    BURIED;

    public static BodyEnvironment byId(int id) {
        BodyEnvironment[] all = values();
        return id >= 0 && id < all.length ? all[id] : GROUND;
    }
}
