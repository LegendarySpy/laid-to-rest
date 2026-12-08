package dev.garon.laidtorest.menu;

import dev.garon.laidtorest.LaidToRest;
import dev.garon.laidtorest.corpse.SceneCause;
import dev.garon.laidtorest.inventory.CustodyEntry;
import dev.garon.laidtorest.inventory.SlotAddress;
import dev.garon.laidtorest.storage.CorpseRecord;
import dev.garon.laidtorest.storage.CorpseStore;
import dev.garon.laidtorest.storage.DeathHistory;
import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.MenuConstructor;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.ResolvableProfile;
import org.jspecify.annotations.Nullable;

/** Read-only view of a player's recent deaths: what each one left behind, with anything already taken marked. */
public final class HistoryMenu extends AbstractContainerMenu {
    public static final int BUTTON_PREV = 0;
    public static final int BUTTON_NEXT = 1;
    public static final int BUTTON_SELECT = 100;

    /** The list of deaths sits left of the body view. */
    public static final int DETAIL_X = 116;
    public static final int STRIP_Y = 34;
    public static final int GRID_Y = 57;

    private static final int D_SELECTED = 0;
    private static final int D_PAGE = 1;
    private static final int D_PAGES = 2;
    private static final int D_TAKEN_MASK = 3;
    private static final int DATA_SIZE = D_TAKEN_MASK + 3;

    public enum Status { IN_BODY, BURIED, LOST, RECOVERED }

    public record Row(SceneCause cause, Component message, long epochMillis, ResourceLocation dimension, BlockPos pos, int stacksLeft, Status status) {
        static final StreamCodec<RegistryFriendlyByteBuf, Row> STREAM_CODEC = StreamCodec.of((buf, r) -> {
            buf.writeVarInt(r.cause.ordinal());
            ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, r.message);
            buf.writeVarLong(r.epochMillis);
            ResourceLocation.STREAM_CODEC.encode(buf, r.dimension);
            BlockPos.STREAM_CODEC.encode(buf, r.pos);
            buf.writeVarInt(r.stacksLeft);
            buf.writeVarInt(r.status.ordinal());
        }, buf -> new Row(
            SceneCause.values()[Math.clamp(buf.readVarInt(), 0, SceneCause.values().length - 1)],
            ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf),
            buf.readVarLong(),
            ResourceLocation.STREAM_CODEC.decode(buf),
            BlockPos.STREAM_CODEC.decode(buf),
            buf.readVarInt(),
            Status.values()[Math.clamp(buf.readVarInt(), 0, Status.values().length - 1)]));
    }

    /** Sent when the screen opens: whose deaths these are and one row per death, newest first. */
    public record Data(String owner, ResolvableProfile profile, List<Row> rows) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Data> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, Data::owner,
            ResolvableProfile.STREAM_CODEC, Data::profile,
            Row.STREAM_CODEC.apply(ByteBufCodecs.list(DeathHistory.MAX_DEATHS)), Data::rows,
            Data::new);
    }

    private final Data opening;
    private final List<DeathHistory.Death> deaths;
    private final @Nullable CorpseStore store;
    private final Container display;
    private final ContainerData data = new SimpleContainerData(DATA_SIZE);

    /** Client constructor. */
    public HistoryMenu(int containerId, Inventory inventory, Data opening) {
        this(containerId, opening, List.of(), null);
    }

    private HistoryMenu(int containerId, Data opening, List<DeathHistory.Death> deaths, @Nullable CorpseStore store) {
        super(LaidToRest.historyMenuType(), containerId);
        this.opening = opening;
        this.deaths = deaths;
        this.store = store;
        this.display = store != null ? new Display() : new SimpleContainer(CustodyContainer.SIZE);
        for (int i = 0; i < CustodyContainer.STRIP.length; i++) {
            addSlot(new DisplaySlot(i, DETAIL_X + 8 + i * 18, STRIP_Y));
        }
        for (int row = 0; row < 4; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new DisplaySlot(CustodyContainer.STRIP.length + row * 9 + col, DETAIL_X + 8 + col * 18, GRID_Y + row * 18));
            }
        }
        addDataSlots(data);
        if (store != null) {
            select(0, 0);
        }
    }

    /** Builds the server menu and what its screen needs to open. */
    public static Opening open(CorpseStore store, String owner, ResolvableProfile profile, List<DeathHistory.Death> deaths) {
        List<Row> rows = new ArrayList<>();
        for (DeathHistory.Death d : deaths) {
            CorpseRecord record = store.get(d.corpseId());
            Status status = record == null || !record.hasOutstanding() ? Status.RECOVERED
                : record.burialAnchor != null ? Status.BURIED
                : !record.bodyAvailable ? Status.LOST
                : Status.IN_BODY;
            BlockPos pos = record != null && status != Status.RECOVERED ? BlockPos.containing(record.anchor) : d.pos();
            ResourceLocation dimension = (record != null && status != Status.RECOVERED ? record.dimension : d.dimension()).location();
            rows.add(new Row(d.cause(), d.message(), d.epochMillis(), dimension, pos,
                status == Status.RECOVERED ? 0 : record.outstandingStacks(), status));
        }
        Data data = new Data(owner, profile, rows);
        return new Opening(data, (id, inventory, player) -> new HistoryMenu(id, data, deaths, store));
    }

    public record Opening(Data data, MenuConstructor menu) {
    }

    /** Holds copies, so nothing may ever be taken out of it. */
    private static final class Display extends SimpleContainer {
        Display() {
            super(CustodyContainer.SIZE);
        }

        void show(int slot, ItemStack stack) {
            super.setItem(slot, stack);
        }

        @Override
        public void setItem(int slot, ItemStack stack) {
        }

        @Override
        public ItemStack removeItem(int slot, int amount) {
            return ItemStack.EMPTY;
        }

        @Override
        public ItemStack removeItemNoUpdate(int slot) {
            return ItemStack.EMPTY;
        }
    }

    private final class DisplaySlot extends Slot {
        DisplaySlot(int slot, int x, int y) {
            super(display, slot, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }

        @Override
        public boolean mayPickup(Player player) {
            return false;
        }

        @Override
        public @Nullable Pair<ResourceLocation, ResourceLocation> getNoItemIcon() {
            return getContainerSlot() < CorpseMenu.STRIP_ICONS.length ? Pair.of(InventoryMenu.BLOCK_ATLAS, CorpseMenu.STRIP_ICONS[getContainerSlot()]) : null;
        }
    }

    // ---- client accessors ----

    public Data opening() {
        return opening;
    }

    public int selected() {
        return data.get(D_SELECTED);
    }

    public int page() {
        return data.get(D_PAGE);
    }

    public int pageCount() {
        return Math.max(1, data.get(D_PAGES));
    }

    public boolean isTaken(int slot) {
        int word = slot / 16;
        return word < 3 && (data.get(D_TAKEN_MASK + word) & (1 << (slot % 16))) != 0;
    }

    // ---- server behavior ----

    /** Shows what one death left: what is still in the body as it is now, and what was taken as it was. */
    private void select(int index, int page) {
        if (store == null) {
            return;
        }
        Display shown = (Display) display;
        int[] mask = new int[3];
        for (int i = 0; i < CustodyContainer.SIZE; i++) {
            shown.show(i, ItemStack.EMPTY);
        }
        int pages = 1;
        if (index >= 0 && index < deaths.size()) {
            DeathHistory.Death death = deaths.get(index);
            CorpseRecord record = store.get(death.corpseId());
            List<SlotAddress> origins = death.items().stream().map(DeathHistory.Item::origin).toList();
            int[] slots = new int[CustodyContainer.SIZE];
            pages = CustodyContainer.arrange(origins, 0, slots);
            page = Math.clamp(page, 0, pages - 1);
            CustodyContainer.arrange(origins, page, slots);
            for (int i = 0; i < CustodyContainer.SIZE; i++) {
                if (slots[i] < 0) {
                    continue;
                }
                DeathHistory.Item item = death.items().get(slots[i]);
                CustodyEntry entry = record == null ? null : record.entry(item.entryId());
                int left = entry == null || entry.isLocked() ? 0 : entry.stack().getCount();
                if (left > 0) {
                    shown.show(i, entry.stack().copy());
                } else {
                    ItemStack taken = item.stack().copy();
                    taken.set(DataComponents.LORE, new ItemLore(List.of(
                        Component.translatable("laidtorest.history.taken").withStyle(s -> s.withItalic(false).withColor(ChatFormatting.GRAY)))));
                    shown.show(i, taken);
                    mask[i / 16] |= 1 << (i % 16);
                }
            }
        }
        data.set(D_SELECTED, index);
        data.set(D_PAGE, page);
        data.set(D_PAGES, pages);
        for (int w = 0; w < 3; w++) {
            data.set(D_TAKEN_MASK + w, mask[w]);
        }
        broadcastChanges();
    }

    @Override
    public boolean clickMenuButton(Player player, int buttonId) {
        if (store == null) {
            return false;
        }
        if (buttonId >= BUTTON_SELECT && buttonId < BUTTON_SELECT + deaths.size()) {
            select(buttonId - BUTTON_SELECT, 0);
        } else if (buttonId == BUTTON_PREV || buttonId == BUTTON_NEXT) {
            select(selected(), page() + (buttonId == BUTTON_NEXT ? 1 : -1));
        } else {
            return false;
        }
        return true;
    }

    /** Ignores every click, including item-defined click behaviour that could pull copies out of the display. */
    @Override
    public void clicked(int slotIndex, int buttonNum, ClickType input, Player player) {
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slotIndex) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }
}
