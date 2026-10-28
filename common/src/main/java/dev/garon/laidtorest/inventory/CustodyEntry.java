package dev.garon.laidtorest.inventory;

import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** One recoverable stack; undecodable payloads are kept raw and locked until repaired. */
public final class CustodyEntry {
    private final int id;
    private final SlotAddress origin;
    private ItemStack stack;
    private final @Nullable Tag opaquePayload;
    private final @Nullable String decodeError;

    public CustodyEntry(int id, SlotAddress origin, ItemStack stack) {
        this.id = id;
        this.origin = origin;
        this.stack = stack;
        this.opaquePayload = null;
        this.decodeError = null;
    }

    public CustodyEntry(int id, SlotAddress origin, Tag opaquePayload, String decodeError) {
        this.id = id;
        this.origin = origin;
        this.stack = ItemStack.EMPTY;
        this.opaquePayload = opaquePayload;
        this.decodeError = decodeError;
    }

    public int id() {
        return id;
    }

    public SlotAddress origin() {
        return origin;
    }

    /** The live stack. Callers must go through {@link #debit} to change quantity. */
    public ItemStack stack() {
        return stack;
    }

    public boolean isLocked() {
        return opaquePayload != null;
    }

    public @Nullable Tag opaquePayload() {
        return opaquePayload;
    }

    public @Nullable String decodeError() {
        return decodeError;
    }

    /** Outstanding means it still counts against completion: either items remain or the payload is locked. */
    public boolean isOutstanding() {
        return isLocked() || !stack.isEmpty();
    }

    void debit(int amount) {
        if (amount < 0 || amount > stack.getCount()) {
            throw new IllegalArgumentException("debit " + amount + " of " + stack.getCount());
        }
        stack.shrink(amount);
        if (stack.isEmpty()) {
            stack = ItemStack.EMPTY;
        }
    }
}
