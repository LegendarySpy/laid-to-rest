package dev.garon.laidtorest.menu;

import dev.garon.laidtorest.LaidToRest;
import dev.garon.laidtorest.corpse.CorpseEntity;
import dev.garon.laidtorest.inventory.RecoveryResult;
import dev.garon.laidtorest.inventory.RecoveryService;
import dev.garon.laidtorest.storage.CorpseRecord;
import com.mojang.datafixers.util.Pair;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** One recovery screen for equipment, inventory and extra entries. Withdrawal only. */
public final class CorpseMenu extends AbstractContainerMenu {
    public static final int BUTTON_TAKE_ALL = 0;
    public static final int BUTTON_PREV = 2;
    public static final int BUTTON_NEXT = 3;

    public static final int STRIP_Y = 34;
    public static final int GRID_Y = 57;
    public static final int INVENTORY_Y = 144;
    public static final int IMAGE_HEIGHT = INVENTORY_Y + 82;

    // Data slot layout; container data travels as shorts, so wide values are split.
    private static final int D_ENTITY_LO = 0;
    private static final int D_ENTITY_HI = 1;
    private static final int D_PAGE = 2;
    private static final int D_PAGES = 3;
    private static final int D_MOVED = 4;
    private static final int D_REMAINING = 5;
    private static final int D_LOCKED = 6;
    private static final int D_RESULT = 7;
    private static final int D_LOCK_MASK = 8;
    private static final int D_RESULT_SEQ = 11;
    private static final int DATA_SIZE = D_RESULT_SEQ + 1;

    public static final int RESULT_PRESENT = 1;
    public static final int RESULT_REFUSED = 2;
    public static final int RESULT_KEPT_GEAR = 4;

    private final Container container;
    private final @Nullable CustodyContainer custody;
    private final @Nullable CorpseEntity body;
    private final ContainerData data;

    /** Client constructor. */
    public CorpseMenu(int containerId, Inventory playerInventory) {
        this(containerId, playerInventory, new SimpleContainer(CustodyContainer.SIZE), null, new SimpleContainerData(DATA_SIZE));
    }

    /** Server constructor. */
    public CorpseMenu(int containerId, Inventory playerInventory, CorpseRecord record, CorpseEntity body, ServerPlayer viewer) {
        this(containerId, playerInventory, new CustodyContainer(record, viewer), body, new SimpleContainerData(DATA_SIZE));
    }

    private CorpseMenu(int containerId, Inventory playerInventory, Container container, @Nullable CorpseEntity body, ContainerData data) {
        super(LaidToRest.menuType(), containerId);
        this.container = container;
        this.custody = container instanceof CustodyContainer c ? c : null;
        this.body = body;
        this.data = data;
        for (int i = 0; i < CustodyContainer.STRIP.length; i++) {
            addSlot(new CorpseSlot(container, i, 8 + i * 18, STRIP_Y));
        }
        for (int row = 0; row < 4; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new CorpseSlot(container, CustodyContainer.STRIP.length + row * 9 + col, 8 + col * 18, GRID_Y + row * 18));
            }
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(playerInventory, col + row * 9 + 9, 8 + col * 18, INVENTORY_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(playerInventory, col, 8 + col * 18, INVENTORY_Y + 58));
        }
        addDataSlots(data);
        if (body != null) {
            data.set(D_ENTITY_LO, body.getId() & 0xFFFF);
            data.set(D_ENTITY_HI, (body.getId() >>> 16) & 0xFFFF);
            updatePageData();
        }
    }

    private final class CorpseSlot extends Slot {
        CorpseSlot(Container container, int slot, int x, int y) {
            super(container, slot, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }

        @Override
        public boolean mayPickup(Player player) {
            return custody == null || custody.stillValid(player);
        }

        @Override
        public @Nullable Pair<ResourceLocation, ResourceLocation> getNoItemIcon() {
            return getContainerSlot() < STRIP_ICONS.length ? Pair.of(InventoryMenu.BLOCK_ATLAS, STRIP_ICONS[getContainerSlot()]) : null;
        }
    }

    private static final ResourceLocation[] STRIP_ICONS = {
        InventoryMenu.EMPTY_ARMOR_SLOT_HELMET, InventoryMenu.EMPTY_ARMOR_SLOT_CHESTPLATE, InventoryMenu.EMPTY_ARMOR_SLOT_LEGGINGS,
        InventoryMenu.EMPTY_ARMOR_SLOT_BOOTS, InventoryMenu.EMPTY_ARMOR_SLOT_SHIELD
    };

    // ---- client accessors ----

    public int bodyEntityId() {
        return (data.get(D_ENTITY_LO) & 0xFFFF) | ((data.get(D_ENTITY_HI) & 0xFFFF) << 16);
    }

    public int page() {
        return data.get(D_PAGE);
    }

    public int pageCount() {
        return Math.max(1, data.get(D_PAGES));
    }

    public boolean isSlotLocked(int slot) {
        int word = slot / 16;
        return word < 3 && (data.get(D_LOCK_MASK + word) & (1 << (slot % 16))) != 0;
    }

    /** Increments with every button result, so the screen can tell a repeated result from an old one. */
    public int resultSequence() {
        return data.get(D_RESULT_SEQ);
    }

    /** Last button result, or null if no button has been used yet. */
    public @Nullable RecoveryResult lastResult() {
        int flags = data.get(D_RESULT);
        if ((flags & RESULT_PRESENT) == 0) {
            return null;
        }
        return new RecoveryResult(data.get(D_MOVED), data.get(D_REMAINING), data.get(D_LOCKED), (flags & RESULT_KEPT_GEAR) != 0,
            (flags & RESULT_REFUSED) != 0);
    }

    // ---- server behavior ----

    @Override
    public boolean clickMenuButton(Player player, int buttonId) {
        if (custody == null || !(player instanceof ServerPlayer sp) || !stillValid(player)) {
            return false;
        }
        switch (buttonId) {
            case BUTTON_TAKE_ALL -> {
                RecoveryResult r = RecoveryService.recover(sp, custody.record());
                data.set(D_MOVED, r.movedStacks());
                data.set(D_REMAINING, r.remainingStacks());
                data.set(D_LOCKED, r.lockedStacks());
                data.set(D_RESULT, RESULT_PRESENT | (r.refused() ? RESULT_REFUSED : 0) | (r.keptCurrentGear() ? RESULT_KEPT_GEAR : 0));
                data.set(D_RESULT_SEQ, (data.get(D_RESULT_SEQ) + 1) & 0x7FFF);
            }
            case BUTTON_PREV -> custody.setPage(custody.page() - 1);
            case BUTTON_NEXT -> custody.setPage(custody.page() + 1);
            default -> {
                return false;
            }
        }
        updatePageData();
        broadcastChanges();
        return true;
    }

    private void updatePageData() {
        if (custody == null) {
            return;
        }
        data.set(D_PAGE, custody.page());
        data.set(D_PAGES, custody.pageCount());
        int[] mask = new int[3];
        for (int i = 0; i < CustodyContainer.SIZE; i++) {
            if (custody.isLocked(i)) {
                mask[i / 16] |= 1 << (i % 16);
            }
        }
        for (int w = 0; w < 3; w++) {
            data.set(D_LOCK_MASK + w, mask[w]);
        }
    }

    @Override
    public void clicked(int slotIndex, int buttonNum, ClickType input, Player player) {
        if (custody != null && !stillValid(player)) {
            return;
        }
        super.clicked(slotIndex, buttonNum, input, player);
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack carried, Slot target) {
        return target.container != container && super.canTakeItemForPickAll(carried, target);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slotIndex) {
        if (slotIndex < 0 || slotIndex >= CustodyContainer.SIZE) {
            // Shift-clicking your own items never deposits into a body.
            return ItemStack.EMPTY;
        }
        Slot slot = slots.get(slotIndex);
        ItemStack copy = slot.getItem().copy();
        if (copy.isEmpty() || !slot.mayPickup(player)) {
            return ItemStack.EMPTY;
        }
        int before = copy.getCount();
        int invStart = CustodyContainer.SIZE;
        moveItemStackTo(copy, invStart, invStart + 36, true);
        int accepted = before - copy.getCount();
        if (accepted > 0) {
            slot.remove(accepted);
        }
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        if (custody == null) {
            return true;
        }
        return custody.stillValid(player) && body != null && body.isAlive() && body.withinReach(player);
    }
}
