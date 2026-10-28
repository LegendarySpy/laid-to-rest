package dev.garon.laidtorest.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.garon.laidtorest.LaidToRest;
import dev.garon.laidtorest.corpse.CorpseEntity;
import dev.garon.laidtorest.inventory.CustodyEntry;
import dev.garon.laidtorest.storage.CorpseRecord;
import dev.garon.laidtorest.storage.CorpseStore;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.phys.Vec3;

/** Player self-service ({@code /laidtorest bodies}) and operator inspection, repair and cleanup. */
public final class LaidToRestCommands {
    private LaidToRestCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal(LaidToRest.MOD_ID)
            .then(Commands.literal("bodies").executes(LaidToRestCommands::ownBodies))
            .then(Commands.literal("list")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .executes(ctx -> list(ctx, null))
                .then(Commands.argument("owner", StringArgumentType.word())
                    .executes(ctx -> list(ctx, StringArgumentType.getString(ctx, "owner")))))
            .then(Commands.literal("inspect")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.argument("corpse", UuidArgument.uuid()).executes(LaidToRestCommands::inspect)))
            .then(Commands.literal("repair")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.argument("corpse", UuidArgument.uuid()).executes(LaidToRestCommands::repair)))
            .then(Commands.literal("tp")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.argument("corpse", UuidArgument.uuid()).executes(LaidToRestCommands::teleport)))
            .then(Commands.literal("delete")
                .requires(Commands.hasPermission(Commands.LEVEL_ADMINS))
                .then(Commands.argument("corpse", UuidArgument.uuid())
                    .then(Commands.literal("confirm").executes(LaidToRestCommands::delete)))));
    }

    private static int ownBodies(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        List<CorpseRecord> mine = store(ctx).ownedBy(player.getUUID());
        if (mine.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatable("laidtorest.command.no_bodies"), false);
            return 0;
        }
        for (CorpseRecord r : mine) {
            ctx.getSource().sendSuccess(() -> describe(r, false), false);
        }
        return mine.size();
    }

    private static int list(CommandContext<CommandSourceStack> ctx, String owner) {
        int n = 0;
        for (CorpseRecord r : store(ctx).all()) {
            if (owner == null || r.ownerName.equalsIgnoreCase(owner)) {
                ctx.getSource().sendSuccess(() -> describe(r, true), false);
                n++;
            }
        }
        int count = n;
        ctx.getSource().sendSuccess(() -> Component.translatable("laidtorest.command.count", count), false);
        return n;
    }

    private static int inspect(CommandContext<CommandSourceStack> ctx) {
        CorpseRecord r = find(ctx);
        if (r == null) {
            return 0;
        }
        CommandSourceStack src = ctx.getSource();
        src.sendSuccess(() -> describe(r, true), false);
        src.sendSuccess(() -> Component.literal("  lifecycle=" + r.lifecycle + " revision=" + r.revision + " environment=" + r.environment
            + " pose=" + r.pose + " cause=" + r.cause + " loadedAge=" + r.loadedAgeTicks + " projection="
            + store(ctx).projection(r.id)).withStyle(ChatFormatting.GRAY), false);
        for (CustodyEntry e : r.entries()) {
            if (!e.isOutstanding()) {
                continue;
            }
            Component line = e.isLocked()
                ? Component.literal("  #" + e.id() + " LOCKED: " + e.decodeError()).withStyle(ChatFormatting.RED)
                : Component.literal("  #" + e.id() + " " + e.stack().getCount() + "x ").append(e.stack().getHoverName())
                    .append(Component.literal("  from " + e.origin().provider() + "/" + e.origin().group() + "/" + e.origin().index())
                        .withStyle(ChatFormatting.DARK_GRAY));
            src.sendSuccess(() -> line, false);
        }
        return 1;
    }

    private static int repair(CommandContext<CommandSourceStack> ctx) {
        CorpseRecord r = find(ctx);
        if (r == null) {
            return 0;
        }
        CorpseStore store = store(ctx);
        UUID projection = store.projection(r.id);
        ServerLevel level = ctx.getSource().getServer().getLevel(r.dimension);
        if (level == null) {
            ctx.getSource().sendFailure(Component.translatable("laidtorest.command.no_dimension", r.dimension.identifier().toString()));
            return 0;
        }
        if (projection != null && level.getEntity(projection) instanceof CorpseEntity) {
            ctx.getSource().sendFailure(Component.translatable("laidtorest.command.has_body"));
            return 0;
        }
        if (!level.isLoaded(net.minecraft.core.BlockPos.containing(r.anchor))) {
            ctx.getSource().sendFailure(Component.translatable("laidtorest.command.unloaded"));
            return 0;
        }
        CorpseEntity.spawn(level, r);
        store.markDirty(r);
        ctx.getSource().sendSuccess(() -> Component.translatable("laidtorest.command.repaired", r.id.toString()), true);
        return 1;
    }

    private static int teleport(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        CorpseRecord r = find(ctx);
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ServerLevel level = r == null ? null : ctx.getSource().getServer().getLevel(r.dimension);
        if (r == null || level == null) {
            return 0;
        }
        Vec3 p = r.anchor;
        player.teleportTo(level, p.x, p.y + 0.5, p.z, java.util.Set.<Relative>of(), player.getYRot(), player.getXRot(), true);
        return 1;
    }

    private static int delete(CommandContext<CommandSourceStack> ctx) {
        CorpseRecord r = find(ctx);
        if (r == null) {
            return 0;
        }
        CorpseStore store = store(ctx);
        UUID projection = store.projection(r.id);
        ServerLevel level = ctx.getSource().getServer().getLevel(r.dimension);
        r.deleteContents();
        r.lifecycle = CorpseRecord.Lifecycle.RECOVERED;
        r.recoveredEpochMillis = System.currentTimeMillis();
        store.commit(r);
        if (projection != null && level != null && level.getEntity(projection) instanceof CorpseEntity body) {
            body.discard();
        }
        store.complete(r);
        LaidToRest.LOG.warn("{} deleted the contents of corpse {} owned by {}", ctx.getSource().getTextName(), r.id, r.ownerName);
        ctx.getSource().sendSuccess(() -> Component.translatable("laidtorest.command.deleted", r.id.toString()), true);
        return 1;
    }

    private static MutableComponent describe(CorpseRecord r, boolean operator) {
        Vec3 p = r.anchor;
        String coords = String.format(Locale.ROOT, "%d %d %d", (int) Math.floor(p.x), (int) Math.floor(p.y), (int) Math.floor(p.z));
        MutableComponent line = Component.literal(operator ? r.ownerName + " " : "")
            .append(Component.literal(coords).withStyle(ChatFormatting.AQUA))
            .append(Component.literal(" " + r.dimension.identifier().getPath()).withStyle(ChatFormatting.GRAY))
            .append(Component.translatable("laidtorest.command.stacks", r.outstandingStacks()).withStyle(ChatFormatting.YELLOW));
        if (r.burialAnchor != null) {
            line.append(Component.translatable("laidtorest.status.buried").withStyle(ChatFormatting.GOLD));
        }
        if (!r.bodyAvailable) {
            line.append(Component.translatable("laidtorest.status.unavailable").withStyle(ChatFormatting.RED));
        }
        if (operator) {
            line.withStyle(s -> s.withClickEvent(new ClickEvent.SuggestCommand("/laidtorest inspect " + r.id))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal(r.id.toString()))));
        }
        return line;
    }

    private static CorpseStore store(CommandContext<CommandSourceStack> ctx) {
        return CorpseStore.get(ctx.getSource().getServer());
    }

    private static CorpseRecord find(CommandContext<CommandSourceStack> ctx) {
        UUID id = UuidArgument.getUuid(ctx, "corpse");
        CorpseRecord r = store(ctx).get(id);
        if (r == null) {
            ctx.getSource().sendFailure(Component.translatable("laidtorest.command.not_found", id.toString()));
        }
        return r;
    }
}
