package com.junnio.villager.client.ui;

//? if >=1.21.11 {

import com.junnio.villager.client.Config;
import com.junnio.villager.client.PriceMath;
import com.junnio.villager.client.TradeCapture;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import it.unimi.dsi.fastutil.objects.Object2IntMap;

import java.util.ArrayList;
import java.util.List;

/** Side panel next to the vanilla trade screen with price breakdowns. */
public final class TradeOverlay {
    private static final int GUI_W = 276;
    private static final int GUI_H = 166;

    private TradeOverlay() {}

    public static void render(Screen screen, GuiGraphics g) {
        if (!Config.get().tradeOverlayEnabled) return;
        if (!(screen instanceof MerchantScreen ms)) return;
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        MerchantMenu menu = ms.getMenu();
        MerchantOffers offers = menu.getOffers();
        if (offers.isEmpty()) return;

        List<Component> lines = new ArrayList<>();
        boolean wandering = TradeCapture.currentMerchant() instanceof WanderingTrader;
        int level = menu.getTraderLevel();
        int xp = menu.getTraderXp();
        if (!wandering) {
            int next = PriceMath.xpForNextLevel(level);
            MutableComponent head = Component.translatable("merchant.level." + level).withStyle(ChatFormatting.GOLD);
            head.append(Component.literal("  "));
            head.append(next > 0
                    ? Component.translatable("villagerhelper.overlay.xp", xp, next).withStyle(ChatFormatting.GRAY)
                    : Component.translatable("villagerhelper.overlay.xp_max", xp).withStyle(ChatFormatting.GRAY));
            lines.add(head);
            lines.add(xp == 0
                    ? Component.translatable("villagerhelper.overlay.unlocked").withStyle(ChatFormatting.GREEN)
                    : Component.translatable("villagerhelper.overlay.locked").withStyle(ChatFormatting.DARK_GRAY));
        }

        int heroAmp = PriceMath.heroAmplifier();
        if (heroAmp >= 0) {
            int pct = (int) Math.round((0.3 + 0.0625 * heroAmp) * 100);
            lines.add(Component.translatable("villagerhelper.overlay.hero", heroAmp + 1, pct).withStyle(ChatFormatting.AQUA));
        }

        // Best reputation estimate: the offer where floor() loses the least precision.
        Integer estRep = null;
        float bestMult = 0;
        for (MerchantOffer o : offers) {
            if (o.getPriceMultiplier() > bestMult && o.getCostA().getCount() > 1) {
                PriceMath.Breakdown b = PriceMath.breakdown(o);
                estRep = b.estimatedReputation();
                bestMult = o.getPriceMultiplier();
            }
        }
        if (!wandering && estRep != null) {
            lines.add(Component.translatable("villagerhelper.overlay.reputation", estRep).withStyle(
                    estRep > 0 ? ChatFormatting.GREEN : estRep < 0 ? ChatFormatting.RED : ChatFormatting.GRAY));
        }
        lines.add(Component.empty());

        int i = 1;
        for (MerchantOffer o : offers) {
            PriceMath.Breakdown b = PriceMath.breakdown(o);
            MutableComponent line = Component.literal(i++ + ". ").withStyle(ChatFormatting.DARK_GRAY);
            line.append(resultName(o.getResult()));
            lines.add(line);

            MutableComponent price = Component.literal("   ");
            ChatFormatting col = b.finalPrice() < b.base() ? ChatFormatting.GREEN
                    : b.finalPrice() > b.base() ? ChatFormatting.RED : ChatFormatting.WHITE;
            price.append(Component.literal(b.base() + " → ").withStyle(ChatFormatting.GRAY));
            price.append(Component.literal(String.valueOf(b.finalPrice())).withStyle(col));
            price.append(Component.literal(" ").append(o.getCostA().getHoverName()).withStyle(ChatFormatting.GRAY));
            List<String> parts = new ArrayList<>();
            if (b.demandExtra() > 0) parts.add(Component.translatable("villagerhelper.overlay.demand", b.demandExtra()).getString());
            if (b.reputationDiscount() != 0) parts.add(Component.translatable("villagerhelper.overlay.rep", -b.reputationDiscount()).getString());
            if (b.heroDiscount() > 0) parts.add(Component.translatable("villagerhelper.overlay.herodisc", b.heroDiscount()).getString());
            if (!parts.isEmpty()) price.append(Component.literal(" [" + String.join(", ", parts) + "]").withStyle(ChatFormatting.DARK_AQUA));
            boolean out = o.isOutOfStock();
            price.append(Component.literal("  " + (o.getMaxUses() - o.getUses()) + "/" + o.getMaxUses())
                    .withStyle(out ? ChatFormatting.RED : ChatFormatting.DARK_GRAY));
            lines.add(price);
        }

        lines.add(Component.empty());
        if (mc.level != null && !wandering) {
            long t = mc.level.getDayTime() % 24000L;
            boolean work = t >= 2000 && t < 9000;
            lines.add(Component.translatable(work ? "villagerhelper.overlay.worktime" : "villagerhelper.overlay.offtime", t)
                    .withStyle(work ? ChatFormatting.GREEN : ChatFormatting.GRAY));
        }

        int guiRight = (screen.width + GUI_W) / 2;
        int guiLeft = (screen.width - GUI_W) / 2;
        int spaceRight = screen.width - guiRight - 6;
        int spaceLeft = guiLeft - 6;
        int panelW;
        int x;
        if (spaceRight >= 120 || spaceRight >= spaceLeft) {
            panelW = spaceRight;
            x = guiRight + 4;
        } else {
            panelW = spaceLeft;
            x = 2;
        }
        panelW = Math.min(panelW, 260);
        if (panelW < 60) return;
        int y = Math.max(2, (screen.height - GUI_H) / 2);
        drawPanel(g, font, lines, x, y, panelW, screen.height - y - 2);
    }

    public static Component resultName(ItemStack stack) {
        List<String> names = new ArrayList<>();
        for (ItemEnchantments ench : List.of(
                stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY),
                stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY))) {
            for (Object2IntMap.Entry<Holder<Enchantment>> e : ench.entrySet()) {
                names.add(Enchantment.getFullname(e.getKey(), e.getIntValue()).getString());
            }
        }
        MutableComponent c = Component.empty();
        if (stack.getCount() > 1) c.append(stack.getCount() + "× ");
        c.append(stack.getHoverName());
        if (!names.isEmpty()) {
            c.append(Component.literal(" (" + String.join(", ", names) + ")").withStyle(ChatFormatting.LIGHT_PURPLE));
        }
        return c;
    }

    /** Draws lines with a dark background, cutting text that is too wide or too long. */
    public static void drawPanel(GuiGraphics g, Font font, List<Component> lines, int x, int y, int maxW, int maxH) {
        int w = 0;
        for (Component c : lines) w = Math.max(w, font.width(c));
        w = Math.min(w, maxW - 6);
        int lineH = font.lineHeight + 1;
        int maxLines = Math.max(1, (maxH - 6) / lineH);
        int n = Math.min(lines.size(), maxLines);
        int alpha = (int) (0xC8 * Config.get().opacity());
        g.fill(x, y, x + w + 6, y + n * lineH + 5, (alpha << 24) | 0x1E140C);
        g.renderOutline(x, y, w + 6, n * lineH + 5, (Math.min(255, alpha + 40) << 24) | 0x6E4B32);
        for (int i = 0; i < n; i++) {
            Component c = lines.get(i);
            if (font.width(c) > w) {
                g.drawString(font, font.split(c, w).get(0), x + 3, y + 3 + i * lineH, 0xFFFFFFFF, true);
            } else {
                g.drawString(font, c, x + 3, y + 3 + i * lineH, 0xFFFFFFFF, true);
            }
        }
    }
}
//?}
