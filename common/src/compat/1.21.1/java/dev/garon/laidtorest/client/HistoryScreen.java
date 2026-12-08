package dev.garon.laidtorest.client;

import static dev.garon.laidtorest.client.CorpseScreen.HEADER;
import static dev.garon.laidtorest.client.CorpseScreen.HEADER_DIM;
import static dev.garon.laidtorest.client.CorpseScreen.HEADER_EDGE;
import static dev.garon.laidtorest.client.CorpseScreen.HEADER_H;
import static dev.garon.laidtorest.client.CorpseScreen.HEADER_TEXT;
import static dev.garon.laidtorest.client.CorpseScreen.HEADER_Y;
import static dev.garon.laidtorest.client.CorpseScreen.LIGHT;
import static dev.garon.laidtorest.client.CorpseScreen.SLOT_DARK;
import static dev.garon.laidtorest.client.CorpseScreen.TEXT;

import dev.garon.laidtorest.menu.CustodyContainer;
import dev.garon.laidtorest.menu.HistoryMenu;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import org.jspecify.annotations.Nullable;

/** A player's recent deaths on the left; on the right, what the selected one left behind, laid out like the body screen. */
public class HistoryScreen extends AbstractContainerScreen<HistoryMenu> {
    private static final int DX = HistoryMenu.DETAIL_X;
    private static final int LIST_X = 6;
    private static final int LIST_Y = 6;
    private static final int ROW_W = DX - 10;
    private static final int ROW_H = 22;
    private static final int ROWS = 6;
    private static final int WELL = 0xFFB4B4B4;
    private static final int ROW_HOVER = 0xFFA2A2A2;
    private static final int DIM = 0xFF666666;
    private static final int TAKEN = 0xB08B8B8B;
    private static final int MESSAGE_Y = HistoryMenu.GRID_Y + 4 * 18 + 4;

    private final List<Row> rows = new ArrayList<>();
    private Button prev;
    private Button next;
    private int scroll;

    public HistoryScreen(HistoryMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = DX + 176;
        this.imageHeight = MESSAGE_Y + 15;
    }

    @Override
    protected void init() {
        super.init();
        rows.clear();
        for (int i = 0; i < menu.opening().rows().size(); i++) {
            rows.add(addRenderableWidget(new Row(i)));
        }
        prev = addRenderableWidget(Button.builder(Component.literal("<"), b -> click(HistoryMenu.BUTTON_PREV))
            .bounds(leftPos + DX + 126, topPos + HEADER_Y + 6, 12, 12)
            .tooltip(Tooltip.create(Component.translatable("laidtorest.menu.prev")))
            .build());
        next = addRenderableWidget(Button.builder(Component.literal(">"), b -> click(HistoryMenu.BUTTON_NEXT))
            .bounds(leftPos + DX + 158, topPos + HEADER_Y + 6, 12, 12)
            .tooltip(Tooltip.create(Component.translatable("laidtorest.menu.next")))
            .build());
        layoutRows();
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
        updateWidgets();
    }

    private void updateWidgets() {
        boolean multi = menu.pageCount() > 1;
        prev.visible = multi;
        next.visible = multi;
        prev.active = menu.page() > 0;
        next.active = menu.page() < menu.pageCount() - 1;
    }

    private void layoutRows() {
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            row.visible = i >= scroll && i < scroll + ROWS;
            row.setPosition(leftPos + LIST_X, topPos + LIST_Y + (i - scroll) * ROW_H);
        }
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        boolean overList = x >= leftPos + LIST_X && x < leftPos + LIST_X + ROW_W && y >= topPos + LIST_Y && y < topPos + LIST_Y + ROWS * ROW_H;
        if (overList && rows.size() > ROWS && scrollY != 0) {
            scroll = Math.clamp(scroll - (int) Math.signum(scrollY), 0, rows.size() - ROWS);
            layoutRows();
            return true;
        }
        return super.mouseScrolled(x, y, scrollX, scrollY);
    }

    private HistoryMenu.@Nullable Row selectedRow() {
        int i = menu.selected();
        List<HistoryMenu.Row> all = menu.opening().rows();
        return i >= 0 && i < all.size() ? all.get(i) : null;
    }

    // ---- drawing ----

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        CorpseScreen.panel(g, x, y, imageWidth, imageHeight);

        int wellX = x + LIST_X - 1;
        int wellY = y + LIST_Y - 1;
        g.fill(wellX, wellY, wellX + ROW_W + 2, wellY + ROWS * ROW_H + 2, SLOT_DARK);
        g.fill(wellX + 1, wellY + 1, wellX + ROW_W + 2, wellY + ROWS * ROW_H + 2, LIGHT);
        g.fill(wellX + 1, wellY + 1, wellX + ROW_W + 1, wellY + ROWS * ROW_H + 1, WELL);
        if (rows.size() > ROWS) {
            int track = ROWS * ROW_H;
            int thumb = Math.max(8, track * ROWS / rows.size());
            int top = (track - thumb) * scroll / (rows.size() - ROWS);
            g.fill(x + LIST_X + ROW_W - 2, y + LIST_Y + top, x + LIST_X + ROW_W, y + LIST_Y + top + thumb, SLOT_DARK);
        }

        g.fill(x + DX + 5, y + HEADER_Y, x + imageWidth - 5, y + HEADER_Y + HEADER_H, HEADER_EDGE);
        g.fill(x + DX + 6, y + HEADER_Y + 1, x + imageWidth - 6, y + HEADER_Y + HEADER_H - 1, HEADER);
        for (Slot slot : menu.slots) {
            CorpseScreen.slotFrame(g, x + slot.x - 1, y + slot.y - 1);
        }
        PlayerFaceRenderer.draw(g, minecraft.getSkinManager().getInsecureSkin(menu.opening().profile().gameProfile()), x + DX + 9, y + HEADER_Y + 4, 16);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        for (int i = 0; i < CustodyContainer.SIZE; i++) {
            if (menu.isTaken(i)) {
                Slot s = menu.getSlot(i);
                g.fill(RenderType.guiOverlay(), s.x, s.y, s.x + 16, s.y + 16, TAKEN);
            }
        }
        HistoryMenu.Row row = selectedRow();
        if (row == null) {
            return;
        }
        boolean multi = menu.pageCount() > 1;
        int textX = DX + 30;
        int textRight = multi ? DX + 122 : imageWidth - 9;
        g.drawString(font, CorpseScreen.fit(font, menu.opening().owner(), textRight - textX), textX, HEADER_Y + 4, HEADER_TEXT, true);
        g.drawString(font, CorpseScreen.fit(font, location(row).getString(), textRight - textX), textX, HEADER_Y + 14, HEADER_DIM, false);
        if (multi) {
            String page = (menu.page() + 1) + "/" + menu.pageCount();
            g.drawString(font, page, DX + 148 - font.width(page) / 2, HEADER_Y + 8, HEADER_TEXT, false);
        }
        if (multi && menu.page() > 0) {
            g.drawString(font, Component.translatable("laidtorest.menu.extra"), DX + 8, HistoryMenu.GRID_Y - 10, TEXT, false);
        }
        g.drawString(font, CorpseScreen.fit(font, row.message().getString(), 160), DX + 8, MESSAGE_Y, TEXT, false);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }

    @Override
    protected void renderTooltip(GuiGraphics g, int mouseX, int mouseY) {
        super.renderTooltip(g, mouseX, mouseY);
        HistoryMenu.Row row = selectedRow();
        int rx = mouseX - leftPos;
        int ry = mouseY - topPos;
        if (row != null && rx >= DX + 8 && rx < DX + 168 && ry >= MESSAGE_Y - 1 && ry < MESSAGE_Y + 9 && font.width(row.message()) > 160) {
            g.renderTooltip(font, font.split(row.message(), 220), mouseX, mouseY);
        }
    }

    private static Component location(HistoryMenu.Row row) {
        String path = row.dimension().getPath().replace('_', ' ');
        String dimension = path.isEmpty() ? path : path.substring(0, 1).toUpperCase(Locale.ROOT) + path.substring(1);
        return Component.translatable("laidtorest.history.location", row.pos().getX(), row.pos().getY(), row.pos().getZ(), dimension);
    }

    private static String detail(HistoryMenu.Row row) {
        String ago = CorpseScreen.ago(row.epochMillis()).getString();
        Component status = switch (row.status()) {
            case IN_BODY -> Component.translatable("laidtorest.history.left", row.stacksLeft());
            case BURIED -> Component.translatable("laidtorest.history.buried");
            case LOST -> Component.translatable("laidtorest.history.lost");
            case RECOVERED -> null;
        };
        return status == null ? ago : ago + " · " + status.getString();
    }

    private final class Row extends Button {
        private final int index;

        Row(int index) {
            super(0, 0, ROW_W, ROW_H, CorpseScreen.causeLabel(menu.opening().rows().get(index).cause()),
                b -> click(HistoryMenu.BUTTON_SELECT + index), DEFAULT_NARRATION);
            this.index = index;
            setTooltip(Tooltip.create(menu.opening().rows().get(index).message()));
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            HistoryMenu.Row row = menu.opening().rows().get(index);
            boolean selected = index == menu.selected();
            int x = getX();
            int y = getY();
            if (selected) {
                g.fill(x, y, x + width, y + height, HEADER_EDGE);
                g.fill(x + 1, y + 1, x + width - 1, y + height - 1, HEADER);
            } else if (isHoveredOrFocused()) {
                g.fill(x, y, x + width, y + height, ROW_HOVER);
            }
            g.drawString(font, CorpseScreen.fit(font, getMessage().getString(), width - 8), x + 4, y + 3, selected ? HEADER_TEXT : TEXT, false);
            g.drawString(font, CorpseScreen.fit(font, detail(row), width - 8), x + 4, y + 12, selected ? HEADER_DIM : DIM, false);
        }
    }
}
