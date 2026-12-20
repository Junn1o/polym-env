package com.junnio.villager.client;

//? if >=1.21.11 {

import com.junnio.villager.client.data.OfferRecord;
import com.junnio.villager.client.data.TradeStore;
import com.junnio.villager.client.data.VillagerRecord;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Remembers which merchant the player last right-clicked, and when the trade screen
 * receives its offers, saves them for that merchant.
 */
public final class TradeCapture {
    private static Entity lastInteracted;
    private static long lastInteractTick;
    private static int lastCapturedHash;
    private static Entity currentMerchant;

    private TradeCapture() {}

    public static void onInteract(Entity entity) {
        if (entity instanceof Villager || entity instanceof WanderingTrader) {
            lastInteracted = entity;
            lastInteractTick = Minecraft.getInstance().level != null ? Minecraft.getInstance().level.getGameTime() : 0;
        }
    }

    /** The merchant whose trade screen is open, if we know it. */
    public static Entity currentMerchant() {
        return currentMerchant;
    }

    public static void tick(Minecraft mc) {
        if (!(mc.screen instanceof MerchantScreen screen)) {
            currentMerchant = null;
            lastCapturedHash = 0;
            return;
        }
        if (mc.level == null) return;
        if (currentMerchant == null && lastInteracted != null && mc.level.getGameTime() - lastInteractTick < 100) {
            currentMerchant = lastInteracted;
        }
        if (currentMerchant == null) return;

        MerchantMenu menu = screen.getMenu();
        MerchantOffers offers = menu.getOffers();
        if (offers.isEmpty()) return;
        int hash = fingerprint(menu, offers);
        if (hash == lastCapturedHash) return;
        boolean firstCapture = lastCapturedHash == 0;
        lastCapturedHash = hash;
        VillagerRecord rec = capture(currentMerchant, menu, offers);
        TradeStore.put(rec);
        if (firstCapture) checkWishlist(rec);
    }

    private static int fingerprint(MerchantMenu menu, MerchantOffers offers) {
        int h = 31 * menu.getTraderXp() + menu.getTraderLevel();
        for (MerchantOffer o : offers) {
            h = h * 31 + o.getUses();
            h = h * 31 + o.getCostA().getCount();
            h = h * 31 + o.getResult().getItem().hashCode();
        }
        return h == 0 ? 1 : h;
    }

    public static String professionId(Villager v) {
        return v.getVillagerData().profession().getRegisteredName();
    }

    public static Component professionName(Villager v) {
        Holder<VillagerProfession> p = v.getVillagerData().profession();
        return p.value().name();
    }

    private static VillagerRecord capture(Entity merchant, MerchantMenu menu, MerchantOffers offers) {
        VillagerRecord rec = new VillagerRecord();
        VillagerRecord old = TradeStore.get(merchant.getStringUUID());
        if (old != null) rec.note = old.note;
        rec.uuid = merchant.getStringUUID();
        if (merchant instanceof Villager v) {
            rec.kind = "villager";
            rec.profession = professionId(v);
            rec.professionName = professionName(v).getString();
        } else {
            rec.kind = "wandering_trader";
            rec.profession = "wandering_trader";
            rec.professionName = merchant.getName().getString();
        }
        rec.level = menu.getTraderLevel();
        rec.xp = menu.getTraderXp();
        rec.dimension = merchant.level().dimension().identifier().toString();
        rec.x = merchant.getBlockX();
        rec.y = merchant.getBlockY();
        rec.z = merchant.getBlockZ();
        rec.seenAtMillis = System.currentTimeMillis();
        rec.seenAtGameTime = merchant.level().getGameTime();
        for (MerchantOffer o : offers) rec.offers.add(toRecord(o));
        return rec;
    }

    private static String itemId(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    public static OfferRecord toRecord(MerchantOffer o) {
        OfferRecord r = new OfferRecord();
        ItemStack result = o.getResult();
        r.resultId = itemId(result);
        r.resultName = result.getHoverName().getString();
        r.resultCount = result.getCount();
        r.costAId = itemId(o.getBaseCostA());
        r.costABase = o.getBaseCostA().getCount();
        r.costAFinal = o.getCostA().getCount();
        ItemStack b = o.getCostB();
        if (!b.isEmpty()) {
            r.costBId = itemId(b);
            r.costBCount = b.getCount();
        }
        r.uses = o.getUses();
        r.maxUses = o.getMaxUses();
        r.demand = o.getDemand();
        r.priceMultiplier = o.getPriceMultiplier();
        r.specialPriceDiff = o.getSpecialPriceDiff();
        r.xp = o.getXp();
        r.enchants = new ArrayList<>();
        r.enchantNames = new ArrayList<>();
        for (ItemEnchantments ench : List.of(
                result.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY),
                result.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY))) {
            for (Object2IntMap.Entry<Holder<Enchantment>> e : ench.entrySet()) {
                r.enchants.add(e.getKey().getRegisteredName() + " " + e.getIntValue());
                r.enchantNames.add(Enchantment.getFullname(e.getKey(), e.getIntValue()).getString());
            }
        }
        return r;
    }

    /** Does an enchant entry like "minecraft:mending 1" satisfy a wish like "mending" or "minecraft:efficiency 5"? */
    public static boolean matchesWish(String enchantEntry, String wish) {
        String[] e = enchantEntry.split(" ");
        String[] w = wish.trim().toLowerCase(Locale.ROOT).split("\\s+");
        if (e.length < 1 || w.length < 1 || w[0].isEmpty()) return false;
        String id = e[0];
        String wantId = w[0].contains(":") ? w[0] : "minecraft:" + w[0];
        if (!id.equals(wantId)) return false;
        if (w.length > 1) {
            try {
                int lvl = e.length > 1 ? Integer.parseInt(e[1]) : 1;
                return lvl >= Integer.parseInt(w[1]);
            } catch (NumberFormatException ex) {
                return true;
            }
        }
        return true;
    }

    private static void checkWishlist(VillagerRecord rec) {
        List<String> wishes = Config.get().wishlist;
        if (wishes.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        for (OfferRecord o : rec.offers) {
            for (int i = 0; i < o.enchants.size(); i++) {
                for (String wish : wishes) {
                    if (matchesWish(o.enchants.get(i), wish)) {
                        if (mc.player != null) {
                            mc.player.displayClientMessage(Component.translatable("villagerhelper.wishlist.found",
                                    Component.literal(o.enchantNames.get(i)).withStyle(ChatFormatting.GOLD),
                                    Component.literal(String.valueOf(o.costAFinal)).withStyle(ChatFormatting.GREEN))
                                    .withStyle(ChatFormatting.YELLOW), false);
                            mc.player.playSound(SoundEvents.PLAYER_LEVELUP, 1.0f, 1.0f);
                        }
                        return;
                    }
                }
            }
        }
    }
}
//?}
