package dev.garon.laidtorest.neoforge;

import dev.garon.laidtorest.LaidToRest;
import dev.garon.laidtorest.menu.HistoryMenu;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;

/** Opens the history menu with its data sent along to the client. */
final class HistoryOpener implements LaidToRest.HistoryOpener {
    @Override
    public void open(ServerPlayer player, Component title, HistoryMenu.Opening opening) {
        player.openMenu(new SimpleMenuProvider(opening.menu(), title), buf -> HistoryMenu.Data.STREAM_CODEC.encode(buf, opening.data()));
    }
}
