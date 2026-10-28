package dev.garon.laidtorest.inventory;

import net.minecraft.network.chat.Component;

/** Outcome of one recovery operation, summarized in stacks. */
public record RecoveryResult(int movedStacks, int remainingStacks, int lockedStacks, boolean keptCurrentGear, boolean refused) {
    public static final RecoveryResult REFUSED = new RecoveryResult(0, 0, 0, false, true);

    public boolean completed() {
        return !refused && remainingStacks == 0 && lockedStacks == 0;
    }

    public Component message() {
        if (refused) {
            return Component.translatable("laidtorest.result.refused");
        }
        if (completed()) {
            return movedStacks == 0
                ? Component.translatable("laidtorest.result.empty")
                : Component.translatable("laidtorest.result.all", movedStacks);
        }
        if (movedStacks == 0 && lockedStacks == 0) {
            return Component.translatable("laidtorest.result.full");
        }
        Component base = lockedStacks > 0 && remainingStacks == lockedStacks
            ? Component.translatable("laidtorest.result.partial_locked", movedStacks, lockedStacks)
            : Component.translatable("laidtorest.result.partial", movedStacks, remainingStacks);
        if (keptCurrentGear) {
            return Component.translatable("laidtorest.result.kept_gear", base);
        }
        return base;
    }
}
