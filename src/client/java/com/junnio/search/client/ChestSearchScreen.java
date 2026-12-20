package com.junnio.search.client;

//? if >=1.21.11 {
import com.junnio.search.SearchConstants;
import com.junnio.search.SearchHit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

// Search screen opened from the inventory: type a name, click an item (or press
// Enter to search every item shown), then read the list of containers found.
public final class ChestSearchScreen extends Screen {
    private static final int COLS = 9;
    private static final int GRID_ROWS = 5;
    private static final int SLOT = 18;
    private static final int PAD = 8;
    private static final int PANEL_W = COLS * SLOT + PAD * 2;
    private static final int ROW_H = 11;

    private static final int C_PANEL = 0xF0202228;
    private static final int C_BORDER = 0xFF5A5F6E;
    private static final int C_SLOT = 0xFF2E3138;
    private static final int C_SLOT_HOVER = 0xFF4A5060;
    private static final int C_SLOT_QUERY = 0xFFB08A1E;
    private static final int C_TEXT = 0xFFE6E6E6;
    private static final int C_DIM = 0xFF9AA0AA;
    private static final int C_GOLD = 0xFFFFD24A;
    private static final int C_RED = 0xFFFF6B6B;

    // what the last search box held, so reopening the screen keeps it
    private static String lastText = "";

    private final Screen parent;
    private final List<Entry> allItems = new ArrayList<>();
    private List<Item> shown = List.of();
    private EditBox searchBox;
    private int gridScroll;
    private int resultScroll;
    private int resultRows;
    private int left;
    private int top;
    private int panelH;
    private Component notice;

    public ChestSearchScreen(Screen parent) {
        super(Component.translatable("polym-env.search.title"));
        this.parent = parent;
        for (Item item : BuiltInRegistries.ITEM) {
            if (item == Items.AIR) {
                continue;
            }
            Identifier id = BuiltInRegistries.ITEM.getKey(item);
            String key = normalize(item.getName().getString()) + " " + id.getPath().replace('_', ' ') + " " + id;
            allItems.add(new Entry(item, key));
        }
    }

    @Override
    protected void init() {
        int fixed = 20 + 22 + GRID_ROWS * SLOT + 6 + 24 + 26;
        resultRows = Mth.clamp((height - 20 - fixed) / ROW_H, 3, 12);
        panelH = fixed + resultRows * ROW_H;
        left = (width - PANEL_W) / 2;
        top = Math.max(4, (height - panelH) / 2);

        searchBox = new EditBox(font, left + PAD, top + 18, PANEL_W - PAD * 2, 16, Component.translatable("polym-env.search.box"));
        searchBox.setHint(Component.translatable("polym-env.search.box.hint"));
        searchBox.setMaxLength(64);
        searchBox.setValue(lastText);
        searchBox.setResponder(text -> {
            lastText = text;
            gridScroll = 0;
            notice = null;
            refilter();
        });
        addRenderableWidget(searchBox);
        setInitialFocus(searchBox);

        int buttonsY = top + panelH - 24;
        int half = (PANEL_W - PAD * 2 - 4) / 2;
        addRenderableWidget(Button.builder(Component.translatable("polym-env.search.clear"), b -> ChestSearchClient.clearHighlights())
                .bounds(left + PAD, buttonsY, half, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.back"), b -> onClose())
                .bounds(left + PAD + half + 4, buttonsY, half, 18).build());
        refilter();
    }

    private void refilter() {
        String[] words = normalize(searchBox == null ? "" : searchBox.getValue()).trim().split("\\s+");
        List<Item> out = new ArrayList<>();
        for (Entry e : allItems) {
            boolean ok = true;
            for (String w : words) {
                if (!w.isEmpty() && !e.key.contains(w)) {
                    ok = false;
                    break;
                }
            }
            if (ok) {
                out.add(e.item);
            }
        }
        shown = out;
    }

    static String normalize(String s) {
        String n = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return n.replace('đ', 'd');
    }

    private int gridTop() {
        return top + 40;
    }

    private int statusY() {
        return gridTop() + GRID_ROWS * SLOT + 6;
    }

    private int resultsTop() {
        return statusY() + 24;
    }

    private int maxGridScroll() {
        return Math.max(0, (shown.size() + COLS - 1) / COLS - GRID_ROWS);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.renderBackground(g, mouseX, mouseY, delta);
        g.fill(left - 1, top - 1, left + PANEL_W + 1, top + panelH + 1, C_BORDER);
        g.fill(left, top, left + PANEL_W, top + panelH, C_PANEL);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        g.drawString(font, title, left + PAD, top + 6, C_TEXT, false);
        Component radius = Component.translatable("polym-env.search.radius", SearchConstants.RADIUS);
        g.drawString(font, radius, left + PANEL_W - PAD - font.width(radius), top + 6, C_DIM, false);

        renderGrid(g, mouseX, mouseY);
        renderStatus(g);
        renderResults(g, mouseX, mouseY);
    }

    private void renderGrid(GuiGraphics g, int mouseX, int mouseY) {
        gridScroll = Mth.clamp(gridScroll, 0, maxGridScroll());
        int x0 = left + PAD;
        int y0 = gridTop();
        Item hovered = null;
        for (int row = 0; row < GRID_ROWS; row++) {
            for (int col = 0; col < COLS; col++) {
                int x = x0 + col * SLOT;
                int y = y0 + row * SLOT;
                int index = (gridScroll + row) * COLS + col;
                boolean over = mouseX >= x && mouseX < x + SLOT && mouseY >= y && mouseY < y + SLOT;
                Item item = index < shown.size() ? shown.get(index) : null;
                int bg = item != null && ChestSearchClient.query.contains(item) ? C_SLOT_QUERY : over && item != null ? C_SLOT_HOVER : C_SLOT;
                g.fill(x, y, x + SLOT - 1, y + SLOT - 1, bg);
                if (item != null) {
                    g.renderItem(new ItemStack(item), x + 1, y + 1);
                    if (over) {
                        hovered = item;
                    }
                }
            }
        }
        if (shown.isEmpty()) {
            g.drawCenteredString(font, Component.translatable("polym-env.search.no_items"), left + PANEL_W / 2, y0 + GRID_ROWS * SLOT / 2 - 4, C_DIM);
        }
        int max = maxGridScroll();
        if (max > 0) {
            int trackH = GRID_ROWS * SLOT - 1;
            int barH = Math.max(8, trackH * GRID_ROWS / (max + GRID_ROWS));
            int barY = y0 + (trackH - barH) * gridScroll / max;
            g.fill(left + PANEL_W - 5, y0, left + PANEL_W - 3, y0 + trackH, C_SLOT);
            g.fill(left + PANEL_W - 5, barY, left + PANEL_W - 3, barY + barH, C_DIM);
        }
        if (hovered != null) {
            g.setTooltipForNextFrame(font, new ItemStack(hovered), mouseX, mouseY);
        }
    }

    private void renderStatus(GuiGraphics g) {
        int y = statusY();
        long now = System.currentTimeMillis();
        Component text;
        int color = C_TEXT;
        if (notice != null) {
            text = notice;
            color = C_RED;
        } else {
            switch (ChestSearchClient.state) {
                case SEARCHING -> {
                    text = Component.translatable("polym-env.search.searching", ".".repeat((int) (now / 300 % 4)));
                    color = C_GOLD;
                }
                case COOLDOWN -> {
                    long wait = Math.max(0, ChestSearchClient.cooldownUntil - now);
                    text = wait > 0
                            ? Component.translatable("polym-env.search.cooldown", String.format(Locale.ROOT, "%.1f", wait / 1000.0))
                            : Component.translatable("polym-env.search.ready");
                    color = wait > 0 ? C_RED : C_DIM;
                }
                case DONE -> {
                    text = ChestSearchClient.summary().copy().append(
                            Component.translatable("polym-env.search.scanned", ChestSearchClient.scanned));
                    if (ChestSearchClient.truncated) {
                        text = text.copy().append(Component.translatable("polym-env.search.truncated", ChestSearchClient.hits.size()));
                    }
                    color = ChestSearchClient.hits.isEmpty() ? C_RED : C_GOLD;
                }
                case NOT_ON_SERVER -> {
                    text = Component.translatable("polym-env.search.not_on_server");
                    color = C_RED;
                }
                default -> {
                    text = Component.translatable("polym-env.search.help");
                    color = C_DIM;
                }
            }
        }
        // up to two lines, so longer Vietnamese messages still fit
        List<net.minecraft.util.FormattedCharSequence> lines = font.split(text, PANEL_W - PAD * 2);
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            g.drawString(font, lines.get(i), left + PAD, y + i * 10, color, false);
        }
    }

    private void renderResults(GuiGraphics g, int mouseX, int mouseY) {
        List<SearchHit> hits = ChestSearchClient.state == ChestSearchClient.State.DONE
                || ChestSearchClient.state == ChestSearchClient.State.COOLDOWN ? ChestSearchClient.hits : List.of();
        int y0 = resultsTop();
        int x0 = left + PAD;
        int w = PANEL_W - PAD * 2;
        g.fill(x0, y0, x0 + w, y0 + resultRows * ROW_H, 0x60000000);
        resultScroll = Mth.clamp(resultScroll, 0, Math.max(0, hits.size() - resultRows));
        Minecraft mc = Minecraft.getInstance();
        BlockPos me = mc.player == null ? BlockPos.ZERO : mc.player.blockPosition();
        for (int i = 0; i < resultRows && resultScroll + i < hits.size(); i++) {
            SearchHit hit = hits.get(resultScroll + i);
            BlockPos p = hit.pos();
            int dist = (int) Math.round(Math.sqrt(p.distSqr(me)));
            String where = p.getX() + ", " + p.getY() + ", " + p.getZ();
            int y = y0 + i * ROW_H + 2;
            g.drawString(font, where, x0 + 2, y, C_TEXT, false);
            String meta = dist + "m  x" + hit.total();
            g.drawString(font, meta, x0 + w - 2 - font.width(meta), y, hit.nested() > 0 ? C_GOLD : C_DIM, false);
            if (mouseX >= x0 && mouseX < x0 + w && mouseY >= y - 2 && mouseY < y - 2 + ROW_H) {
                g.setTooltipForNextFrame(hit.nested() > 0
                        ? Component.translatable("polym-env.search.row.nested", hit.count(), hit.nested())
                        : Component.translatable("polym-env.search.row", hit.count()), mouseX, mouseY);
            }
        }
        if (hits.size() > resultRows) {
            String more = (resultScroll + 1) + "-" + Math.min(hits.size(), resultScroll + resultRows) + "/" + hits.size();
            g.drawString(font, more, x0 + w - font.width(more), y0 - 10, C_DIM, false);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            int x0 = left + PAD;
            int y0 = gridTop();
            double mx = event.x();
            double my = event.y();
            if (mx >= x0 && mx < x0 + COLS * SLOT && my >= y0 && my < y0 + GRID_ROWS * SLOT) {
                int col = (int) (mx - x0) / SLOT;
                int row = (int) (my - y0) / SLOT;
                int index = (gridScroll + row) * COLS + col;
                if (index < shown.size()) {
                    startSearch(List.of(shown.get(index)));
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int step = scrollY > 0 ? -1 : scrollY < 0 ? 1 : 0;
        if (mouseY >= resultsTop()) {
            resultScroll += step;
        } else {
            gridScroll = Mth.clamp(gridScroll + step, 0, maxGridScroll());
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) && searchBox.isFocused()) {
            if (searchBox.getValue().isBlank() || shown.isEmpty()) {
                return true;
            }
            if (shown.size() > SearchConstants.MAX_ITEMS_PER_QUERY) {
                notice = Component.translatable("polym-env.search.too_many", shown.size(), SearchConstants.MAX_ITEMS_PER_QUERY);
                return true;
            }
            startSearch(shown);
            return true;
        }
        return super.keyPressed(event);
    }

    private void startSearch(List<Item> items) {
        notice = null;
        if (!ChestSearchClient.canSearch()) {
            long wait = Math.max(0, ChestSearchClient.cooldownUntil - System.currentTimeMillis());
            notice = ChestSearchClient.state == ChestSearchClient.State.SEARCHING
                    ? Component.translatable("polym-env.search.busy")
                    : Component.translatable("polym-env.search.cooldown", String.format(Locale.ROOT, "%.1f", wait / 1000.0));
            return;
        }
        resultScroll = 0;
        ChestSearchClient.search(items);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private record Entry(Item item, String key) {
    }
}
//?}
