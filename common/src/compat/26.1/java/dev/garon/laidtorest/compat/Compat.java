package dev.garon.laidtorest.compat;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.material.PushReaction;

public final class Compat {
    private Compat() {
    }

    public static PushReaction pistonIgnore() {
        return PushReaction.IGNORE;
    }

    public static boolean isSpider(EntityType<?> type) {
        return type == EntityType.SPIDER || type == EntityType.CAVE_SPIDER;
    }

    public static ArgumentType<String> word() {
        return StringArgumentType.word();
    }
}
