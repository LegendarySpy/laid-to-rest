package dev.garon.laidtorest.client;

import dev.garon.laidtorest.corpse.CorpseEntity;
import dev.garon.laidtorest.inventory.RecoveryResult;
import dev.garon.laidtorest.menu.CorpseMenu;
import dev.garon.laidtorest.menu.CustodyContainer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** Vanilla-styled recovery screen: owner header, worn strip with Take all, inventory grid. */
public class CorpseScreen extends AbstractContainerScreen<CorpseMenu> {
    private static final int BG = 0xFFC6C6C6;
    private static final int LIGHT = 0xFFFFFFFF;
    private static final int SHADOW = 0xFF555555;
    private static final int SLOT_DARK = 0xFF373737;
    private static final int SLOT_FILL = 0xFF8B8B8B;
    private static final int TEXT = 0xFF404040;
    private static final int HEADER = 0xFF3A3D46;
    private static final int HEADER_EDGE = 0xFF24262C;
    private static final int HEADER_TEXT = 0xFFEDE6D3;
    private static final int HEADER_DIM = 0xFFB5AE9C;
    private static final int OK = 0xFF2E6B2E;
    private static final int WARN = 0xFF8A5A12;
    private static final int BAD = 0xFF8E2A2A;

    private static final int HEADER_Y = 5;
    private static final int HEADER_H = 24;
    private static final int BUTTON_X = 102;
    private static final int RESULT_TICKS = 100;

    private Button take;
    private Button prev;
    private Button next;
    private int seenSequence = -1;
    private int resultTicks;

    public CorpseScreen(CorpseMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = 176;
        this.imageHeight = CorpseMenu.IMAGE_HEIGHT;
        this.inventoryLabelY = CorpseMenu.INVENTORY_Y - 11;
    }

    @Override
    protected void init() {
        super.init();
        take = addRenderableWidget(new IconButton(leftPos + BUTTON_X, topPos + CorpseMenu.STRIP_Y - 1, 22, 18,
            new ItemStack(Items.CHEST), Component.translatable("laidtorest.menu.take"),
            Component.translatable("laidtorest.menu.take.tooltip").withStyle(ChatFormatting.GRAY), b -> click(CorpseMenu.BUTTON_TAKE_ALL)));
        prev = addRenderableWidget(Button.builder(Component.literal("<"), b -> click(CorpseMenu.BUTTON_PREV))
            .bounds(leftPos + 126, topPos + HEADER_Y + 6, 12, 12)
            .tooltip(Tooltip.create(Component.translatable("laidtorest.menu.prev")))
            .build());
        next = addRenderableWidget(Button.builder(Component.literal(">"), b -> click(CorpseMenu.BUTTON_NEXT))
            .bounds(leftPos + 158, topPos + HEADER_Y + 6, 12, 12)
            .tooltip(Tooltip.create(Component.translatable("laidtorest.menu.next")))
            .build());
        updateWidgets();
    }

    private void click(int button) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, button);
        }
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (menu.resultSequence() != seenSequence) {
            if (seenSequence != -1 || menu.lastResult() != null) {
                resultTicks = RESULT_TICKS;
            }
            seenSequence = menu.resultSequence();
        } else if (resultTicks > 0) {
            resultTicks--;
        }
        updateWidgets();
    }

    private void updateWidgets() {
        boolean multi = menu.pageCount() > 1;
        prev.visible = multi;
        next.visible = multi;
        prev.active = menu.page() > 0;
        next.active = menu.page() < menu.pageCount() - 1;
        boolean any = hasItems();
        take.active = any;
    }

    private boolean hasItems() {
        for (int i = 0; i < CustodyContainer.SIZE; i++) {
            if (menu.getSlot(i).hasItem()) {
                return true;
            }
        }
        return menu.pageCount() > 1;
    }

    // ---- background ----

    @Override
    protected void renderBg(GuiGraphics g, float a, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        panel(g, x, y, imageWidth, imageHeight);

        // Header band.
        g.fill(x + 5, y + HEADER_Y, x + imageWidth - 5, y + HEADER_Y + HEADER_H, HEADER_EDGE);
        g.fill(x + 6, y + HEADER_Y + 1, x + imageWidth - 6, y + HEADER_Y + HEADER_H - 1, HEADER);

        for (Slot slot : menu.slots) {
            slotFrame(g, x + slot.x - 1, y + slot.y - 1);
        }
        for (int i = 0; i < CustodyContainer.SIZE; i++) {
            if (menu.isSlotLocked(i)) {
                Slot s = menu.getSlot(i);
                g.fill(x + s.x, y + s.y, x + s.x + 16, y + s.y + 16, 0x80A02020);
            }
        }

        CorpseEntity body = body();
        if (body != null) {
            PlayerFaceRenderer.draw(g, minecraft.getSkinManager().getInsecureSkin(body.profile().gameProfile()), x + 9, y + HEADER_Y + 4, 16);
        }
    }

    private static void panel(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x + 1, y, x + w - 1, y + h, 0xFF000000);
        g.fill(x, y + 1, x + w, y + h - 1, 0xFF000000);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, LIGHT);
        g.fill(x + 3, y + 3, x + w - 1, y + h - 1, SHADOW);
        g.fill(x + 3, y + 3, x + w - 3, y + h - 3, BG);
    }

    private static void slotFrame(GuiGraphics g, int x, int y) {
        g.fill(x, y, x + 18, y + 18, SLOT_DARK);
        g.fill(x + 1, y + 1, x + 18, y + 18, LIGHT);
        g.fill(x + 1, y + 1, x + 17, y + 17, SLOT_FILL);
    }

    // ---- labels ----

    @Override
    protected void renderLabels(GuiGraphics g, int xm, int ym) {
        boolean multi = menu.pageCount() > 1;
        int textRight = multi ? 122 : imageWidth - 9;
        int textX = 30;
        CorpseEntity body = body();
        String name = body != null ? body.ownerName() : title.getString();
        g.drawString(font, fit(name, textRight - textX), textX, HEADER_Y + 4, HEADER_TEXT, true);
        if (body != null) {
            String detail = causeLabel(body).getString() + " · " + ago(body.deathEpochMillis()).getString();
            g.drawString(font, fit(detail, textRight - textX), textX, HEADER_Y + 14, HEADER_DIM, false);
        }
        if (multi) {
            String page = (menu.page() + 1) + "/" + menu.pageCount();
            g.drawString(font, page, 148 - font.width(page) / 2, HEADER_Y + 8, HEADER_TEXT, false);
        }

        if (multi && menu.page() > 0) {
            g.drawString(font, Component.translatable("laidtorest.menu.extra"), 8, CorpseMenu.GRID_Y - 10, TEXT, false);
        }

        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, TEXT, false);
    }

    private String fit(String text, int width) {
        if (font.width(text) <= width) {
            return text;
        }
        return font.plainSubstrByWidth(text, width - font.width("…")) + "…";
    }

    private record Result(Component text, int color) {
    }

    private @Nullable Result result() {
        RecoveryResult r = menu.lastResult();
        if (r != null && resultTicks > 0) {
            int color = r.refused() ? BAD : r.completed() ? OK : WARN;
            return new Result(r.message(), color);
        }
        return hasItems() ? null : new Result(Component.translatable("laidtorest.menu.empty"), OK);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }

    @Override
    protected void renderTooltip(GuiGraphics g, int mouseX, int mouseY) {
        super.renderTooltip(g, mouseX, mouseY);
        if (hoveredSlot != null && hoveredSlot.index < CustodyContainer.SIZE && menu.isSlotLocked(hoveredSlot.index)) {
            g.renderTooltip(font, font.split(Component.translatable("laidtorest.menu.locked"), 180), mouseX, mouseY);
            return;
        }
        CorpseEntity body = body();
        int rx = mouseX - leftPos;
        int ry = mouseY - topPos;
        boolean overHeader = ry >= HEADER_Y && ry < HEADER_Y + HEADER_H && rx >= 6 && rx < (menu.pageCount() > 1 ? 122 : imageWidth - 6);
        Result result = result();
        if (overHeader && result != null) {
            g.renderTooltip(font, font.split(result.text, 220), mouseX, mouseY);
        } else if (body != null && overHeader) {
            List<FormattedCharSequence> seq = new ArrayList<>(font.split(body.deathMessage(), 220));
            seq.add(Component.translatable("laidtorest.menu.location", body.getBlockX(), body.getBlockY(), body.getBlockZ())
                .withStyle(ChatFormatting.GRAY).getVisualOrderText());
            g.renderTooltip(font, seq, mouseX, mouseY);
        }
    }

    private @Nullable CorpseEntity body() {
        if (minecraft == null || minecraft.level == null) {
            return null;
        }
        Entity e = minecraft.level.getEntity(menu.bodyEntityId());
        return e instanceof CorpseEntity c ? c : null;
    }

    static Component causeLabel(CorpseEntity body) {
        return Component.translatable("laidtorest.cause." + body.cause().name().toLowerCase(Locale.ROOT));
    }

    static Component ago(long epochMillis) {
        long minutes = Math.max(0, (System.currentTimeMillis() - epochMillis) / 60_000L);
        if (minutes < 1) {
            return Component.translatable("laidtorest.time.just_now");
        }
        if (minutes < 60) {
            return Component.translatable("laidtorest.time.minutes", minutes);
        }
        if (minutes < 60 * 48) {
            return Component.translatable("laidtorest.time.hours", minutes / 60);
        }
        return Component.translatable("laidtorest.time.days", minutes / (60 * 24));
    }
}
