package dev.garon.laidtorest.neoforge;

import dev.garon.laidtorest.LaidToRest;
import dev.garon.laidtorest.menu.HistoryMenu;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;

/** Opens the history menu with its data sent along to the client. */
final class HistoryOpener implements LaidToRest.HistoryOpener {
    @Override
    public void open(ServerPlayer player, Component title, HistoryMenu.Opening opening) {
        player.openMenu(new MenuProvider() {
            @Override
            public Component getDisplayName() {
                return title;
            }

            @Override
            public AbstractContainerMenu createMenu(int id, Inventory inventory, Player opener) {
                return opening.menu().createMenu(id, inventory, opener);
            }

            @Override
            public void writeClientSideData(AbstractContainerMenu menu, RegistryFriendlyByteBuf buf) {
                HistoryMenu.Data.STREAM_CODEC.encode(buf, opening.data());
            }
        });
    }
}
