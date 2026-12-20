package com.junnio.villager.client.ui;

//? if >=1.21.11 {

import com.junnio.villager.client.Config;
import com.junnio.villager.client.CureTracker;
import com.junnio.villager.client.ServerLink;
import net.minecraft.core.BlockPos;
import com.junnio.villager.client.TradeCapture;
import com.junnio.villager.client.VillageScanner;
import com.junnio.villager.client.VillagerClient;
import com.junnio.villager.client.data.BedStore;
import com.junnio.villager.client.data.OfferRecord;
import com.junnio.villager.client.data.TradeStore;
import com.junnio.villager.client.data.VillagerRecord;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Main window of the mod: a sidebar with tabs, a search box and a list of cards.
 * Layout and look follow a dark "launcher" style, in brown tones.
 */
public class HelperScreen extends Screen {
    // ---- palette (RGB, alpha is applied from the opacity setting) ----
    private static final int C_BG = 0x24180F;
    private static final int C_SIDEBAR = 0x2E1F14;
    private static final int C_SIDEBAR_SEL = 0x4A3222;
    private static final int C_CARD = 0x3A2719;
    private static final int C_CARD_HOVER = 0x4B3321;
    private static final int C_CARD_BORDER = 0x5E412B;
    private static final int C_ICON_BG = 0x2A1C12;
    private static final int C_ACCENT = 0xE0A96A;
    private static final int C_TEXT = 0xF2E4D2;
    private static final int C_MUTED = 0xA88C72;
    private static final int C_GOOD = 0x9BD27A;
    private static final int C_BAD = 0xE07A5F;
    private static final int C_INFO = 0x7FC8D8;

    private static final int SIDEBAR_W = 62;
    private static final int HEADER_H = 40;
    private static final int CARD_H = 34;
    private static final int CARD_GAP = 4;

    enum Tab {
        VILLAGERS(Items.EMERALD, "Dân làng", "Villagers"),
        TRADES(Items.ENCHANTED_BOOK, "Tìm trade", "Trades"),
        WISHLIST(Items.LECTERN, "Wishlist", "Wishlist"),
        VILLAGE(Items.RED_BED, "Quét làng", "Village"),
        CURE(Items.GOLDEN_APPLE, "Chữa zombie", "Curing"),
        SETTINGS(Items.COMPARATOR, "Cài đặt", "Settings");

        final Item icon;
        final String vi, en;

        Tab(Item icon, String vi, String en) {
            this.icon = icon;
            this.vi = vi;
            this.en = en;
        }
    }

    /** A small bordered label on the right of a card, optionally clickable. */
    record Chip(String text, int color, Runnable action) {}

    /** One card in the list. */
    static final class Card {
        ItemStack icon = ItemStack.EMPTY;
        String title = "";
        String suffix = "";
        int titleColor = C_TEXT;
        String subtitle = "";
        int subtitleColor = C_MUTED;
        final List<Chip> chips = new ArrayList<>();
        Runnable onClick;
        String key;
        final List<Component> details = new ArrayList<>();
    }

    record Hit(int x0, int y0, int x1, int y1, Runnable action) {}

    private static Tab lastTab = Tab.VILLAGERS;
    private Tab tab = lastTab;
    private EditBox search;
    private double scroll;
    private int contentHeight;
    private final List<Hit> hits = new ArrayList<>();
    private final Set<String> expanded = new HashSet<>();
    private boolean confirmClear;

    public HelperScreen() {
        super(Component.literal("Villager Helper"));
    }

    private static boolean vi() {
        String lang = Minecraft.getInstance().getLanguageManager().getSelected();
        return lang != null && lang.startsWith("vi");
    }

    private static String t(String vi, String en) {
        return vi() ? vi : en;
    }

    private static int argb(int rgb, float alpha) {
        int a = Math.max(0, Math.min(255, (int) (alpha * 255)));
        return (a << 24) | (rgb & 0xFFFFFF);
    }

    /** "K / cmd" when the key is bound, else just the command. */
    private static String keyOr(net.minecraft.client.KeyMapping key, String fallback) {
        return key.isUnbound() ? fallback : key.getTranslatedKeyMessage().getString() + " / " + fallback;
    }

    private float op() {
        return Config.get().opacity();
    }

    @Override
    protected void init() {
        int boxW = Math.min(240, Math.max(120, width - SIDEBAR_W - 260));
        int boxX = SIDEBAR_W + (width - SIDEBAR_W - boxW) / 2 + 20;
        String old = search != null ? search.getValue() : "";
        search = new EditBox(font, boxX + 6, 16, boxW - 12, 12, Component.literal("search"));
        search.setBordered(false);
        search.setMaxLength(64);
        search.setTextColor(argb(C_TEXT, 1f));
        search.setHint(Component.literal(t("Gõ để tìm…", "Start typing to search…")));
        search.setValue(old);
        search.setResponder(s -> scroll = 0);
        addRenderableWidget(search);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ------------------------------------------------------------------ render

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        float o = op();
        if (o >= 0.99f) renderBlurredBackground(g);
        g.fill(0, 0, width, height, argb(C_BG, 0.80f * o));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        hits.clear();
        float o = op();
        renderSidebar(g, mouseX, mouseY, o);
        renderHeader(g, mouseX, mouseY, o);
        renderCards(g, mouseX, mouseY, o);
        super.render(g, mouseX, mouseY, delta); // search box
    }

    private void renderSidebar(GuiGraphics g, int mx, int my, float o) {
        g.fill(0, 0, SIDEBAR_W, height, argb(C_SIDEBAR, 0.92f * o));
        g.fill(SIDEBAR_W - 1, 0, SIDEBAR_W, height, argb(C_CARD_BORDER, o));
        int itemH = 36;
        int y = Math.max(HEADER_H + 4, (height - Tab.values().length * itemH) / 2);
        for (Tab t : Tab.values()) {
            boolean sel = t == tab;
            boolean hover = mx < SIDEBAR_W && my >= y && my < y + itemH;
            if (sel || hover) g.fill(0, y, SIDEBAR_W - 1, y + itemH, argb(sel ? C_SIDEBAR_SEL : C_CARD, (sel ? 0.95f : 0.6f) * o));
            if (sel) g.fill(0, y, 2, y + itemH, argb(C_ACCENT, 1f));
            g.renderItem(new ItemStack(t.icon), SIDEBAR_W / 2 - 8, y + 4);
            String label = vi() ? t.vi : t.en;
            int lw = font.width(label);
            if (lw > SIDEBAR_W - 4) {
                g.pose().pushMatrix();
                float s = (SIDEBAR_W - 4) / (float) lw;
                g.pose().translate(SIDEBAR_W / 2f - lw * s / 2f, y + 23);
                g.pose().scale(s, s);
                g.drawString(font, label, 0, 0, argb(sel ? C_ACCENT : C_TEXT, 1f), false);
                g.pose().popMatrix();
            } else {
                g.drawString(font, label, SIDEBAR_W / 2 - lw / 2, y + 23, argb(sel ? C_ACCENT : C_TEXT, 1f), false);
            }
            final Tab target = t;
            hits.add(new Hit(0, y, SIDEBAR_W, y + itemH, () -> {
                tab = target;
                lastTab = target;
                scroll = 0;
                confirmClear = false;
            }));
            y += itemH;
        }
    }

    private void renderHeader(GuiGraphics g, int mx, int my, float o) {
        // Big title
        g.pose().pushMatrix();
        g.pose().translate(SIDEBAR_W + 10, 6);
        g.pose().scale(2f, 2f);
        g.drawString(font, "Villager Helper", 0, 0, argb(C_ACCENT, 1f), true);
        g.pose().popMatrix();
        String version = FabricLoader.getInstance().getModContainer(VillagerClient.MOD_ID)
                .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("");
        int titleW = font.width("Villager Helper") * 2;
        g.drawString(font, "v" + version.replaceAll("\\+.*", ""), SIDEBAR_W + 14 + titleW, 14, argb(C_MUTED, 1f), false);
        g.drawString(font, t("Hỗ trợ giao dịch dân làng · ", "Villager trading helper · ") + TradeStore.worldKey(),
                SIDEBAR_W + 12, 26, argb(C_MUTED, 1f), false);

        // Search box frame
        int bx = search.getX() - 6, by = search.getY() - 5, bw = search.getWidth() + 12, bh = 20;
        g.fill(bx, by, bx + bw, by + bh, argb(C_ICON_BG, 0.95f * Math.max(o, 0.6f)));
        g.renderOutline(bx, by, bw, bh, argb(search.isFocused() ? C_ACCENT : C_CARD_BORDER, 1f));
        boolean searchVisible = tab == Tab.VILLAGERS || tab == Tab.TRADES || tab == Tab.WISHLIST;
        search.setVisible(searchVisible);
        if (!searchVisible) {
            g.drawString(font, t("(không dùng ở tab này)", "(not used on this tab)"), bx + 6, by + 6, argb(C_MUTED, 0.7f), false);
        }

        // Opacity chip (top right)
        String opText = t("Độ mờ ", "Opacity ") + Math.round(o * 100) + "%"
                + (VillagerClient.opacityKey().isUnbound() ? "" : " [" + VillagerClient.opacityKey().getTranslatedKeyMessage().getString() + "]");
        int cw = font.width(opText) + 12;
        int cx = width - cw - 8;
        drawChip(g, cx, 12, opText, C_ACCENT, mx, my, () -> Config.get().cycleOpacity());
    }

    private int drawChip(GuiGraphics g, int x, int y, String text, int color, int mx, int my, Runnable action) {
        int w = font.width(text) + 10;
        int h = 14;
        boolean hover = action != null && mx >= x && mx < x + w && my >= y && my < y + h;
        g.fill(x, y, x + w, y + h, argb(hover ? C_CARD_HOVER : C_ICON_BG, Math.max(0.85f * op(), 0.55f)));
        g.renderOutline(x, y, w, h, argb(color, 1f));
        g.drawString(font, text, x + 5, y + 3, argb(color, 1f), false);
        if (action != null) hits.add(new Hit(x, y, x + w, y + h, action));
        return w;
    }

    private void renderCards(GuiGraphics g, int mx, int my, float o) {
        int x0 = SIDEBAR_W + 8, y0 = HEADER_H + 4, x1 = width - 8, y1 = height - 6;
        List<Card> cards = buildCards();
        int total = 0;
        for (Card c : cards) total += cardHeight(c) + CARD_GAP;
        contentHeight = total;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, contentHeight - (y1 - y0))));

        g.enableScissor(x0, y0, x1, y1);
        int y = y0 - (int) scroll;
        for (Card c : cards) {
            int ch = cardHeight(c);
            if (y + ch >= y0 && y <= y1) drawCard(g, c, x0, y, x1 - x0 - 6, ch, mx, my, o, y0, y1);
            y += ch + CARD_GAP;
        }
        g.disableScissor();

        // scrollbar
        int viewH = y1 - y0;
        if (contentHeight > viewH) {
            int barH = Math.max(20, viewH * viewH / contentHeight);
            int barY = y0 + (int) ((viewH - barH) * (scroll / (contentHeight - viewH)));
            g.fill(x1 - 3, y0, x1, y1, argb(C_ICON_BG, 0.8f * o));
            g.fill(x1 - 3, barY, x1, barY + barH, argb(C_ACCENT, 0.9f));
        }
    }

    private int cardHeight(Card c) {
        int h = CARD_H;
        if (c.key != null && expanded.contains(c.key)) h += 4 + c.details.size() * 10;
        return h;
    }

    private void drawCard(GuiGraphics g, Card c, int x, int y, int w, int h, int mx, int my, float o, int clipY0, int clipY1) {
        boolean hover = mx >= x && mx < x + w && my >= Math.max(y, clipY0) && my < Math.min(y + h, clipY1);
        g.fill(x, y, x + w, y + h, argb(hover && c.onClick != null ? C_CARD_HOVER : C_CARD, 0.88f * o + 0.1f));
        g.renderOutline(x, y, w, h, argb(C_CARD_BORDER, Math.max(o, 0.5f)));
        // icon box
        g.fill(x + 2, y + 2, x + 32, y + 32, argb(C_ICON_BG, 0.9f * o + 0.1f));
        if (!c.icon.isEmpty()) {
            g.pose().pushMatrix();
            g.pose().translate(x + 5, y + 5);
            g.pose().scale(1.5f, 1.5f);
            g.renderItem(c.icon, 0, 0);
            g.pose().popMatrix();
        }
        // chips first, so the text knows how much room it has
        int cx = x + w - 6;
        int chipsLeft = cx;
        for (int i = c.chips.size() - 1; i >= 0; i--) {
            Chip chip = c.chips.get(i);
            int cw = font.width(chip.text()) + 10;
            cx -= cw;
            Runnable act = chip.action();
            boolean visible = y + 10 >= clipY0 && y + 24 <= clipY1;
            drawChip(g, cx, y + 10, chip.text(), chip.color(), mx, my, visible ? act : null);
            cx -= 4;
            chipsLeft = cx;
        }
        int textX = x + 38;
        int maxTextW = Math.max(20, chipsLeft - textX - 4);
        String title = c.title + (c.suffix.isEmpty() ? "" : "  ");
        drawClipped(g, title, textX, y + 7, maxTextW, c.titleColor);
        if (!c.suffix.isEmpty()) {
            int tw = font.width(title);
            if (tw < maxTextW) drawClipped(g, c.suffix, textX + tw, y + 7, maxTextW - tw, C_MUTED);
        }
        drawClipped(g, c.subtitle, textX, y + 20, maxTextW, c.subtitleColor);
        if (c.key != null && expanded.contains(c.key)) {
            int dy = y + CARD_H + 2;
            for (Component line : c.details) {
                drawClipped(g, line, textX, dy, w - 44);
                dy += 10;
            }
        }
        if (c.onClick != null) {
            int hy0 = Math.max(y, clipY0), hy1 = Math.min(y + h, clipY1);
            if (hy1 > hy0) hits.add(new Hit(x, hy0, chipsLeft, hy1, c.onClick));
        }
    }

    private void drawClipped(GuiGraphics g, String s, int x, int y, int maxW, int color) {
        drawClipped(g, Component.literal(s).withColor(color), x, y, maxW);
    }

    private void drawClipped(GuiGraphics g, Component c, int x, int y, int maxW) {
        if (font.width(c) <= maxW) {
            g.drawString(font, c, x, y, argb(0xFFFFFF, 1f), false);
        } else {
            var lines = font.split(c, Math.max(10, maxW));
            if (!lines.isEmpty()) g.drawString(font, lines.get(0), x, y, argb(0xFFFFFF, 1f), false);
        }
    }

    // ------------------------------------------------------------------ cards per tab

    private String query() {
        return search == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
    }

    private List<Card> buildCards() {
        return switch (tab) {
            case VILLAGERS -> villagerCards();
            case TRADES -> tradeCards();
            case WISHLIST -> wishlistCards();
            case VILLAGE -> villageCards();
            case CURE -> cureCards();
            case SETTINGS -> settingsCards();
        };
    }

    private Card hint(Item icon, String title, String subtitle) {
        Card c = new Card();
        c.icon = new ItemStack(icon);
        c.title = title;
        c.titleColor = C_ACCENT;
        c.subtitle = subtitle;
        return c;
    }

    private double distanceTo(VillagerRecord v) {
        var p = Minecraft.getInstance().player;
        if (p == null) return 0;
        return Math.sqrt(p.distanceToSqr(v.x + 0.5, v.y, v.z + 0.5));
    }

    private static String shortId(String id) {
        if (id == null) return "";
        String s = id.startsWith("minecraft:") ? id.substring(10) : id;
        return s.equals("emerald") ? "em" : s.replace('_', ' ');
    }

    private static String offerName(OfferRecord o) {
        String n = o.enchantNames.isEmpty() ? o.resultName : String.join(", ", o.enchantNames);
        return o.resultCount > 1 ? o.resultCount + "× " + n : n;
    }

    private static Component offerLine(OfferRecord o) {
        String price = o.costAFinal + " " + shortId(o.costAId) + (o.costBId != null ? " + " + o.costBCount + " " + shortId(o.costBId) : "");
        var line = Component.literal("• ").withColor(C_MUTED)
                .append(Component.literal(offerName(o)).withColor(o.enchantNames.isEmpty() ? C_TEXT : 0xD9A0FF))
                .append(Component.literal("  " + price).withColor(C_GOOD));
        if (o.costAFinal != o.costABase) {
            line.append(Component.literal(" (" + t("gốc ", "base ") + o.costABase + ")").withColor(C_MUTED));
        }
        line.append(Component.literal("  " + (o.maxUses - o.uses) + "/" + o.maxUses).withColor(o.outOfStock() ? C_BAD : C_MUTED));
        return line;
    }

    private boolean matches(VillagerRecord v, String q) {
        if (q.isEmpty()) return true;
        StringBuilder sb = new StringBuilder();
        sb.append(v.professionName).append(' ').append(v.profession).append(' ');
        if (v.note != null) sb.append(v.note).append(' ');
        for (OfferRecord o : v.offers) {
            sb.append(o.resultName).append(' ').append(o.resultId).append(' ')
                    .append(String.join(" ", o.enchantNames)).append(' ').append(String.join(" ", o.enchants)).append(' ');
        }
        return sb.toString().toLowerCase(Locale.ROOT).contains(q);
    }

    private List<Card> villagerCards() {
        List<Card> out = new ArrayList<>();
        String q = query();
        List<VillagerRecord> list = new ArrayList<>();
        for (VillagerRecord v : TradeStore.all()) if (matches(v, q)) list.add(v);
        list.sort(Comparator.comparingDouble(this::distanceTo));
        if (list.isEmpty()) {
            out.add(hint(Items.EMERALD, q.isEmpty() ? t("Chưa lưu dân làng nào", "No villagers saved yet")
                            : t("Không có kết quả", "No results"),
                    t("Mở bảng trade của dân làng 1 lần, mod sẽ tự lưu.", "Open a villager's trade screen once to save it.")));
            return out;
        }
        for (VillagerRecord v : list) {
            Card c = new Card();
            c.key = "v:" + v.uuid;
            c.icon = new ItemStack(VillageScanner.iconFor(v.profession));
            c.title = v.professionName == null ? "?" : v.professionName;
            if (!"wandering_trader".equals(v.kind)) {
                c.suffix = Component.translatable("merchant.level." + v.level).getString() + (v.xp == 0 ? t(" · chưa khóa", " · not locked") : "");
            }
            List<String> highlights = new ArrayList<>();
            for (OfferRecord o : v.offers) if (!o.enchantNames.isEmpty()) highlights.add(String.join(", ", o.enchantNames) + " " + o.costAFinal);
            String top = highlights.isEmpty() ? v.offers.size() + " trade" : String.join(" · ", highlights);
            c.subtitle = v.x + " " + v.y + " " + v.z + " (" + (int) distanceTo(v) + "m) · " + top
                    + (v.note != null && !v.note.isBlank() ? " · ✎ " + v.note : "");
            BedStore.Bed bed = BedStore.get(v.uuid);
            c.chips.add(new Chip(bed != null ? t("Giường ✓", "Bed ✓") : t("Giường ?", "Bed ?"), bed != null ? C_GOOD : C_MUTED, null));
            boolean anyOut = v.offers.stream().anyMatch(OfferRecord::outOfStock);
            if (anyOut) c.chips.add(new Chip(t("Có trade hết", "Some sold out"), C_BAD, null));
            var loaded = com.junnio.villager.client.PathSim.findLoaded(v.uuid);
            if (loaded != null) {
                c.chips.add(new Chip(t("Đường tới giường", "Path to bed"), C_INFO, () -> {
                    onClose();
                    com.junnio.villager.client.PathSim.check(Minecraft.getInstance(), loaded);
                }));
            }
            c.chips.add(new Chip(expanded.contains(c.key) ? "▲" : "▼", C_ACCENT, () -> toggle(c.key)));
            c.chips.add(new Chip("✕", C_BAD, () -> TradeStore.remove(v.uuid)));
            for (OfferRecord o : v.offers) c.details.add(offerLine(o));
            c.onClick = () -> toggle(c.key);
            out.add(c);
        }
        return out;
    }

    private void toggle(String key) {
        if (!expanded.remove(key)) expanded.add(key);
    }

    private static ItemStack stackOf(String id) {
        try {
            Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(id));
            return new ItemStack(item);
        } catch (Exception e) {
            return new ItemStack(Items.PAPER);
        }
    }

    private List<Card> tradeCards() {
        List<Card> out = new ArrayList<>();
        String q = query();
        record Row(VillagerRecord v, OfferRecord o) {}
        List<Row> rows = new ArrayList<>();
        for (VillagerRecord v : TradeStore.all()) {
            for (OfferRecord o : v.offers) {
                String hay = (o.resultName + " " + o.resultId + " " + String.join(" ", o.enchantNames) + " "
                        + String.join(" ", o.enchants)).toLowerCase(Locale.ROOT);
                if (q.isEmpty() ? !o.enchantNames.isEmpty() : hay.contains(q)) rows.add(new Row(v, o));
            }
        }
        rows.sort(Comparator.comparing((Row r) -> offerName(r.o())).thenComparingInt(r -> r.o().costAFinal));
        if (rows.isEmpty()) {
            out.add(hint(Items.ENCHANTED_BOOK, q.isEmpty() ? t("Chưa có sách phù phép nào được lưu", "No enchanted books saved")
                            : t("Không có trade nào khớp", "No matching trades"),
                    t("Gõ tên món ở ô tìm kiếm, ví dụ: mending, diamond, bread.", "Type an item above, e.g. mending, diamond, bread.")));
            return out;
        }
        for (Row r : rows) {
            Card c = new Card();
            c.icon = stackOf(r.o().resultId);
            c.title = offerName(r.o());
            c.titleColor = r.o().enchantNames.isEmpty() ? C_TEXT : 0xD9A0FF;
            c.subtitle = r.v().professionName + " · " + r.v().x + " " + r.v().y + " " + r.v().z
                    + " (" + (int) distanceTo(r.v()) + "m)" + (r.v().note != null && !r.v().note.isBlank() ? " · ✎ " + r.v().note : "");
            if (r.o().outOfStock()) c.chips.add(new Chip(t("Hết hàng", "Sold out"), C_BAD, null));
            String price = r.o().costAFinal + " " + shortId(r.o().costAId)
                    + (r.o().costBId != null ? " + " + r.o().costBCount + " " + shortId(r.o().costBId) : "");
            c.chips.add(new Chip(price, r.o().costAFinal < r.o().costABase ? C_GOOD : C_ACCENT, null));
            out.add(c);
        }
        return out;
    }

    private static final String[] SUGGESTED = {
            "mending", "unbreaking 3", "efficiency 5", "fortune 3", "silk_touch", "looting 3", "sharpness 5",
            "protection 4", "feather_falling 4", "power 5", "depth_strider 3", "respiration 3", "aqua_affinity",
            "thorns 3", "fire_protection 4", "blast_protection 4", "projectile_protection 4", "smite 5", "bane_of_arthropods 5",
            "sweeping_edge 3", "fire_aspect 2", "knockback 2", "punch 2", "flame", "infinity", "frost_walker 2", "soul_speed 3",
            "swift_sneak 3"};

    private List<Card> wishlistCards() {
        List<Card> out = new ArrayList<>();
        List<String> wishes = Config.get().wishlist;
        String q = query();
        if (!q.isEmpty() && !wishes.contains(q)) {
            Card add = hint(Items.WRITABLE_BOOK, t("Thêm \"", "Add \"") + q + "\"",
                    t("Ví dụ: mending, efficiency 5 (số = cấp tối thiểu).", "e.g. mending, efficiency 5 (number = minimum level)."));
            add.chips.add(new Chip(t("+ Thêm", "+ Add"), C_GOOD, () -> {
                Config.get().wishlist.add(q);
                Config.save();
                search.setValue("");
            }));
            out.add(add);
        }
        if (wishes.isEmpty()) {
            out.add(hint(Items.LECTERN, t("Wishlist trống", "Wishlist is empty"),
                    t("Thêm enchant bạn cần. Khi reroll thủ thư ra đúng sách, mod sẽ báo.", "Add enchantments; you'll be alerted when a librarian offers one.")));
        }
        for (String w : new ArrayList<>(wishes)) {
            Card c = new Card();
            c.icon = new ItemStack(Items.ENCHANTED_BOOK);
            c.title = w;
            c.titleColor = 0xD9A0FF;
            int sellers = 0, best = Integer.MAX_VALUE;
            for (VillagerRecord v : TradeStore.all()) {
                for (OfferRecord o : v.offers) {
                    for (String e : o.enchants) {
                        if (TradeCapture.matchesWish(e, w)) {
                            sellers++;
                            best = Math.min(best, o.costAFinal);
                        }
                    }
                }
            }
            c.subtitle = sellers == 0 ? t("Chưa có dân làng nào đã lưu bán sách này", "No saved villager sells this yet")
                    : t("Đã có " + sellers + " dân làng bán, rẻ nhất " + best + " em", sellers + " saved villager(s) sell it, cheapest " + best + " em");
            c.subtitleColor = sellers == 0 ? C_MUTED : C_GOOD;
            c.chips.add(new Chip(t("Tìm", "Find"), C_INFO, () -> {
                tab = Tab.TRADES;
                lastTab = tab;
                search.setValue(w.split(" ")[0].replace('_', ' '));
            }));
            c.chips.add(new Chip("✕", C_BAD, () -> {
                Config.get().wishlist.remove(w);
                Config.save();
            }));
            out.add(c);
        }
        // Suggestions
        for (String s : SUGGESTED) {
            if (wishes.contains(s)) continue;
            if (!q.isEmpty() && !s.contains(q.replace(' ', '_')) && !s.contains(q)) continue;
            Card c = new Card();
            c.icon = new ItemStack(Items.BOOK);
            c.title = s;
            c.titleColor = C_MUTED;
            c.subtitle = t("Gợi ý", "Suggestion");
            c.chips.add(new Chip(t("+ Thêm", "+ Add"), C_ACCENT, () -> {
                Config.get().wishlist.add(s);
                Config.save();
            }));
            out.add(c);
        }
        return out;
    }

    private static long lastVillageRequest;

    private void serverVillageCards(List<Card> out) {
        if (!ServerLink.supported()) return;
        long now = System.currentTimeMillis();
        if (now - lastVillageRequest > 3000) {
            lastVillageRequest = now;
            ServerLink.requestVillage(Math.min(64, Config.get().scanRadius));
        }
        var rec = ServerLink.village();
        Card head = hint(Items.BELL, t("Dữ liệu server (chính xác)", "Server data (exact)"),
                rec == null ? t("Đang tải…", "Loading…")
                        : t("Bán kính " + rec.data().radius() + " · tự cập nhật mỗi 3 giây", "Radius " + rec.data().radius() + " · refreshes every 3 s"));
        head.titleColor = C_GOOD;
        head.chips.add(new Chip(t("Hiện trong thế giới", "Show in world"), C_INFO, () -> {
            ServerLink.highlightVillage(20);
            onClose();
        }));
        out.add(head);
        if (rec == null) return;
        var d = rec.data();

        int adults = 0, ready = 0, hungry = 0, noBed = 0, noJob = 0;
        for (var e : d.villagers()) {
            if (e.baby()) continue;
            adults++;
            if (e.canBreed()) ready++;
            if (e.food() < 12) hungry++;
            if (e.home().isEmpty()) noBed++;
            if (e.jobSite().isEmpty()) noJob++;
        }
        Card breed = hint(Items.BREAD, t("Breed", "Breeding"),
                t(ready + " con sẵn sàng · " + hungry + " con thiếu đồ ăn (< 12 điểm) · " + noBed + " con chưa có giường",
                        ready + " ready · " + hungry + " need food (< 12 points) · " + noBed + " without a bed"));
        breed.titleColor = C_TEXT;
        breed.subtitleColor = hungry > 0 ? C_ACCENT : C_GOOD;
        breed.chips.add(new Chip(ready + " / " + adults, ready >= 2 ? C_GOOD : C_ACCENT, null));
        out.add(breed);

        BlockPos me = Minecraft.getInstance().player != null ? Minecraft.getInstance().player.blockPosition() : BlockPos.ZERO;
        String nearest = d.freeBeds().stream().min(Comparator.comparingDouble(p -> p.distSqr(me)))
                .map(p -> t(" · gần nhất ", " · nearest ") + p.getX() + " " + p.getY() + " " + p.getZ()).orElse("");
        Card beds = hint(Items.RED_BED, t("Giường (theo server)", "Beds (server)"),
                t(d.freeBeds().size() + " trống, " + d.claimedBeds().size() + " đã có chủ", d.freeBeds().size() + " free, " + d.claimedBeds().size() + " claimed") + nearest);
        beds.titleColor = C_TEXT;
        beds.subtitleColor = d.freeBeds().isEmpty() ? C_BAD : C_GOOD;
        beds.chips.add(new Chip(t("Trống ", "Free ") + d.freeBeds().size(), d.freeBeds().isEmpty() ? C_BAD : C_GOOD, null));
        out.add(beds);

        java.util.Map<String, Integer> jobs = new java.util.TreeMap<>();
        for (var j : d.freeJobSites()) jobs.merge(j.poiType(), 1, Integer::sum);
        Card jobCard = hint(Items.LECTERN, t("Workstation (theo server)", "Job sites (server)"),
                t(d.freeJobSites().size() + " trống, " + d.claimedJobSites() + " đã có chủ · " + noJob + " người lớn chưa có workstation",
                        d.freeJobSites().size() + " free, " + d.claimedJobSites() + " claimed · " + noJob + " adults without one"));
        jobCard.titleColor = C_TEXT;
        out.add(jobCard);
        for (var e : jobs.entrySet()) {
            String prof = e.getKey();
            Card c = new Card();
            c.icon = new ItemStack(VillageScanner.iconFor(prof));
            c.title = VillageScanner.professionName(prof).getString();
            c.subtitle = t("Workstation trống, chưa ai nhận", "Free job site, not claimed");
            c.chips.add(new Chip(t("Trống " + e.getValue(), e.getValue() + " free"), C_INFO, null));
            out.add(c);
        }
        for (int[] z : d.curingZombies()) {
            Card c = hint(Items.GOLDEN_APPLE, "Zombie villager",
                    z[1] >= 0 ? t("Chữa xong sau " + CureTracker.formatTicks(z[1]), "Cured in " + CureTracker.formatTicks(z[1])) : "?");
            c.titleColor = C_TEXT;
            out.add(c);
        }
    }

    private List<Card> villageCards() {
        List<Card> out = new ArrayList<>();
        serverVillageCards(out);
        VillageScanner.Result r = VillageScanner.last();
        Card head = hint(Items.COMPASS, t("Quét làng quanh bạn", "Scan the village around you"),
                r == null ? t("Bấm Quét để đếm dân làng, giường và workstation.", "Press Scan to count villagers, beds and job sites.")
                        : t("Quét " + ((System.currentTimeMillis() - r.scannedAtMillis) / 1000) + " giây trước · bán kính " + r.radius + ", cao ±" + r.height,
                        "Scanned " + ((System.currentTimeMillis() - r.scannedAtMillis) / 1000) + "s ago · radius " + r.radius + ", height ±" + r.height));
        head.chips.add(new Chip(t("Quét", "Scan"), C_GOOD, () -> VillageScanner.scan(Minecraft.getInstance())));
        out.add(head);
        if (r == null) return out;

        Card pop = hint(Items.VILLAGER_SPAWN_EGG, t("Dân số", "Population"),
                t("Người lớn " + r.adults + " · trẻ con " + r.babies + " · nitwit " + r.nitwits + " · thất nghiệp " + r.unemployed,
                        "Adults " + r.adults + " · babies " + r.babies + " · nitwits " + r.nitwits + " · unemployed " + r.unemployed));
        pop.titleColor = C_TEXT;
        pop.chips.add(new Chip(String.valueOf(r.total()), C_ACCENT, null));
        out.add(pop);

        int free = r.beds - r.total();
        Card beds = hint(Items.RED_BED, t("Giường", "Beds"),
                free > 0 ? t("Còn " + free + " giường trống: breed được (mỗi con cần 3 bánh mì hoặc 12 cà rốt/khoai tây)",
                        free + " free bed(s): breeding possible (3 bread or 12 carrots/potatoes each)")
                        : t("Không còn giường trống: dân làng sẽ không breed", "No free bed: villagers will not breed"));
        beds.titleColor = C_TEXT;
        beds.subtitleColor = free > 0 ? C_GOOD : C_BAD;
        beds.chips.add(new Chip(r.beds + " / " + r.total(), free > 0 ? C_GOOD : C_BAD, null));
        out.add(beds);

        Card sleep = hint(Items.CLOCK, t("Ai đã có giường", "Who has a bed"),
                (r.night ? t("Ban đêm: " + r.sleeping + " đang ngủ, " + (r.total() - r.sleeping) + " còn thức (có thể chưa có giường). ",
                        "Night: " + r.sleeping + " asleep, " + (r.total() - r.sleeping) + " awake (may have no bed). ") : "")
                        + t("Đã biết giường: " + r.knownBed + "/" + r.total(), "Known beds: " + r.knownBed + "/" + r.total()));
        sleep.titleColor = C_TEXT;
        sleep.chips.add(new Chip(r.knownBed + " / " + r.total(), r.knownBed >= r.total() ? C_GOOD : C_ACCENT, null));
        out.add(sleep);

        Card why = hint(Items.HAY_BLOCK, t("Không breed? Kiểm tra đường tới giường", "Not breeding? Check the path to beds"),
                t("Nhìn vào một dân làng và gõ " + keyOr(VillagerClient.pathKey(), "/vh path")
                                + ": mod chạy bộ tìm đường của game, đường xanh = tới được, đỏ = kẹt.",
                        "Look at a villager and use " + keyOr(VillagerClient.pathKey(), "/vh path")
                                + ": green path = reachable, red = stuck."));
        why.titleColor = C_TEXT;
        out.add(why);

        if (r.zombies > 0) {
            Card z = hint(Items.ROTTEN_FLESH, "Zombie villager",
                    t(r.zombies + " con, " + r.curing + " con đang chữa", r.zombies + " found, " + r.curing + " curing"));
            z.titleColor = C_TEXT;
            out.add(z);
        }
        if (r.unemployed > 0 && r.freeSites() == 0) {
            Card h = hint(Items.CRAFTING_TABLE, t("Thiếu workstation", "Missing job sites"),
                    t(r.unemployed + " dân thất nghiệp nhưng không còn workstation trống: đặt thêm.",
                            r.unemployed + " unemployed but no free job site: place more."));
            h.subtitleColor = C_BAD;
            out.add(h);
        }
        for (Map.Entry<String, int[]> e : r.professions.entrySet()) {
            int sites = e.getValue()[0], workers = e.getValue()[1];
            Card c = new Card();
            c.icon = new ItemStack(VillageScanner.iconFor(e.getKey()));
            c.title = VillageScanner.professionName(e.getKey()).getString();
            c.subtitle = t(sites + " workstation · " + workers + " người làm nghề này", sites + " job site(s) · " + workers + " villager(s)");
            int color = sites > workers ? C_INFO : sites < workers ? C_BAD : C_GOOD;
            String status = sites > workers ? t("Trống " + (sites - workers), (sites - workers) + " free")
                    : sites < workers ? t("Thiếu " + (workers - sites), (workers - sites) + " missing") : t("Đủ", "OK");
            c.chips.add(new Chip(status, color, null));
            out.add(c);
        }
        return out;
    }

    private List<Card> cureCards() {
        List<Card> out = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        if (CureTracker.tracked().isEmpty() || mc.level == null || mc.player == null) {
            out.add(hint(Items.GOLDEN_APPLE, t("Không có zombie villager nào đang chữa", "No zombie villager is being cured"),
                    t("Ném thuốc Weakness rồi cho ăn táo vàng. Mất 3–5 phút, nhanh hơn nếu gần thanh sắt/giường.",
                            "Splash Weakness, then feed a golden apple. Takes 3-5 min, faster near iron bars/beds.")));
            return out;
        }
        long now = mc.level.getGameTime();
        for (CureTracker.Tracked tr : CureTracker.tracked().values()) {
            long el = now - tr.startGameTime();
            Card c = new Card();
            c.icon = new ItemStack(Items.GOLDEN_APPLE);
            c.title = "Zombie villager";
            c.subtitle = (int) tr.lastPos().x + " " + (int) tr.lastPos().y + " " + (int) tr.lastPos().z
                    + " (" + (int) mc.player.position().distanceTo(tr.lastPos()) + "m)"
                    + t(" · xong sau ~" + CureTracker.formatTicks(CureTracker.MIN_TICKS - el) + "–" + CureTracker.formatTicks(CureTracker.MAX_TICKS - el),
                    " · done in ~" + CureTracker.formatTicks(CureTracker.MIN_TICKS - el) + "-" + CureTracker.formatTicks(CureTracker.MAX_TICKS - el));
            c.chips.add(new Chip(CureTracker.formatTicks(el), C_GOOD, null));
            out.add(c);
        }
        return out;
    }

    private List<Card> settingsCards() {
        List<Card> out = new ArrayList<>();
        Config cfg = Config.get();
        out.add(toggleCard(Items.SPYGLASS, t("HUD khi nhìn vào dân làng", "HUD when looking at villagers"),
                t("Hiện nghề, cấp, giường và trade đã lưu.", "Shows profession, level, bed and saved trades."),
                cfg.hudEnabled, () -> cfg.hudEnabled = !cfg.hudEnabled));
        out.add(toggleCard(Items.LEATHER_BOOTS, t("Chỉ hiện HUD khi giữ Shift", "Show HUD only while holding Shift"),
                t("Nhìn vào dân làng rồi giữ Shift mới hiện bảng thông tin. Lệnh: /vh shift",
                        "Look at a villager and hold Shift to show the panel. /vh shift"),
                cfg.hudRequireShift, () -> cfg.hudRequireShift = !cfg.hudRequireShift));
        out.add(toggleCard(Items.EMERALD, t("Bảng phân tích giá khi trade", "Price panel on the trade screen"),
                t("Giá gốc → giá thật, cầu, uy tín, hero.", "Base → final price, demand, reputation, hero."),
                cfg.tradeOverlayEnabled, () -> cfg.tradeOverlayEnabled = !cfg.tradeOverlayEnabled));
        out.add(toggleCard(Items.GOLDEN_APPLE, t("Theo dõi chữa zombie", "Zombie cure tracker"),
                t("Đếm giờ và báo khi chữa xong.", "Times cures and tells you when they finish."),
                cfg.cureTrackerEnabled, () -> cfg.cureTrackerEnabled = !cfg.cureTrackerEnabled));

        out.add(toggleCard(Items.WHEAT_SEEDS, t("Tự trồng lại sau khi gặt", "Auto replant after harvest"),
                t("Chỉ phá cây đã chín, tự đặt lại hạt từ hotbar/tay trái. Một số server cấm. Lệnh: /vh replant",
                        "Only breaks mature crops and replants from hotbar/off hand. Some servers forbid it. /vh replant"),
                cfg.autoReplant, () -> cfg.autoReplant = !cfg.autoReplant));

        Card opacity = hint(Items.GLASS_PANE, t("Độ mờ giao diện", "Interface opacity"),
                t("Áp dụng cho cửa sổ này và các khung HUD. Phím tắt: ", "Applies to this window and HUD panels. Key: ")
                        + keyOr(VillagerClient.opacityKey(), t("bấm vào nút % hoặc gán phím", "click the % chip or bind a key")));
        opacity.titleColor = C_TEXT;
        opacity.chips.add(new Chip(Math.round(cfg.opacity() * 100) + "%", C_ACCENT, cfg::cycleOpacity));
        out.add(opacity);

        Card radius = hint(Items.COMPASS, t("Bán kính quét làng", "Village scan radius"),
                t("Ngang " + cfg.scanRadius + " block, dọc ±" + cfg.scanHeight + " block.", "Horizontal " + cfg.scanRadius + ", vertical ±" + cfg.scanHeight + "."));
        radius.titleColor = C_TEXT;
        radius.chips.add(new Chip("−", C_ACCENT, () -> { cfg.scanRadius = Math.max(16, cfg.scanRadius - 16); Config.save(); }));
        radius.chips.add(new Chip(String.valueOf(cfg.scanRadius), C_TEXT, null));
        radius.chips.add(new Chip("+", C_ACCENT, () -> { cfg.scanRadius = Math.min(128, cfg.scanRadius + 16); Config.save(); }));
        out.add(radius);

        Card keys = hint(Items.TRIPWIRE_HOOK, t("Phím tắt", "Keys"),
                t("Mở giao diện: ", "Open window: ") + keyOr(VillagerClient.openKey(), "/vh menu")
                        + t(" · Đường tới giường: ", " · Path to bed: ") + keyOr(VillagerClient.pathKey(), "/vh path")
                        + t(" · HUD: ", " · HUD: ") + keyOr(VillagerClient.hudKey(), "/vh hud")
                        + t(" · Mặc định không gán phím nào", " · No keys are bound by default")
                        + t(" · Đổi trong Options → Controls", " · Change in Options → Controls"));
        keys.titleColor = C_TEXT;
        out.add(keys);

        int count = TradeStore.all().size();
        Card clear = hint(Items.LAVA_BUCKET, t("Xóa toàn bộ trade đã lưu", "Delete all saved trades"),
                t(count + " dân làng đã lưu ở " + TradeStore.worldKey(), count + " villagers saved in " + TradeStore.worldKey()));
        clear.titleColor = C_BAD;
        clear.chips.add(new Chip(confirmClear ? t("Bấm lần nữa để xóa", "Click again to delete") : t("Xóa hết", "Delete all"), C_BAD, () -> {
            if (confirmClear) {
                TradeStore.clear();
                confirmClear = false;
            } else {
                confirmClear = true;
            }
        }));
        out.add(clear);
        return out;
    }

    private Card toggleCard(Item icon, String title, String subtitle, boolean on, Runnable flip) {
        Card c = hint(icon, title, subtitle);
        c.titleColor = C_TEXT;
        c.chips.add(new Chip(on ? t("BẬT", "ON") : t("TẮT", "OFF"), on ? C_GOOD : C_BAD, () -> {
            flip.run();
            Config.save();
        }));
        return c;
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            // chips are added after their card, so search from the end to hit them first
            for (int i = hits.size() - 1; i >= 0; i--) {
                Hit h = hits.get(i);
                if (event.x() >= h.x0() && event.x() < h.x1() && event.y() >= h.y0() && event.y() < h.y1()) {
                    if (search != null && search.isFocused() && !(event.y() < HEADER_H)) search.setFocused(false);
                    Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
                    h.action().run();
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll = Math.max(0, scroll - scrollY * 20);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        boolean typing = search != null && search.isFocused() && search.isVisible();
        if (!typing) {
            if (VillagerClient.opacityKey().matches(event)) {
                Config.get().cycleOpacity();
                return true;
            }
            if (VillagerClient.openKey().matches(event)) {
                onClose();
                return true;
            }
        }
        return super.keyPressed(event);
    }
}
//?}
