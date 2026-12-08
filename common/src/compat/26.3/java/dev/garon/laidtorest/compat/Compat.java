package dev.garon.laidtorest.compat;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.material.PushReaction;

public final class Compat {
    private Compat() {
    }

    public static PushReaction pistonIgnore() {
        return PushReaction.IGNORE_ENTITY;
    }

    public static boolean isSpider(EntityType<?> type) {
        return type == EntityTypes.SPIDER || type == EntityTypes.CAVE_SPIDER;
    }

    public static ArgumentType<String> word() {
        return StringArgumentType.word();
    }
}
