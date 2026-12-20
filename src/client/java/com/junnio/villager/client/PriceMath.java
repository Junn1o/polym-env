package com.junnio.villager.client;

//? if >=1.21.11 {

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * Re-creates vanilla's price math (MerchantOffer#getModifiedCostCount and Villager#updateSpecialPrices)
 * so the overlay can show where a price comes from.
 *
 * final = clamp(base + max(0, floor(base * demand * mult)) + specialPriceDiff, 1, maxStack)
 * specialPriceDiff = -floor(reputation * mult) - max(1, floor((0.3 + 0.0625 * heroAmp) * base))  [hero part only with the effect]
 */
public final class PriceMath {
    private PriceMath() {}

    public record Breakdown(int base, int demandExtra, int heroDiscount, int reputationDiscount,
                            int finalPrice, Integer estimatedReputation) {}

    /** Amplifier of the local player's Hero of the Village effect, or -1. */
    public static int heroAmplifier() {
        var player = Minecraft.getInstance().player;
        if (player == null) return -1;
        MobEffectInstance e = player.getEffect(MobEffects.HERO_OF_THE_VILLAGE);
        return e == null ? -1 : e.getAmplifier();
    }

    public static int heroDiscount(int base, int heroAmp) {
        if (heroAmp < 0) return 0;
        double d = 0.3 + 0.0625 * heroAmp;
        return Math.max((int) Math.floor(d * base), 1);
    }

    public static Breakdown breakdown(MerchantOffer offer) {
        int base = offer.getBaseCostA().getCount();
        float mult = offer.getPriceMultiplier();
        int demandExtra = Math.max(0, Mth.floor(base * offer.getDemand() * mult));
        int hero = heroDiscount(base, heroAmplifier());
        int special = offer.getSpecialPriceDiff();
        // special = -rep - hero  =>  rep part = -(special + hero)
        int repDiscount = -(special + hero);
        Integer estRep = null;
        if (mult > 0f) estRep = Math.round(repDiscount / mult);
        return new Breakdown(base, demandExtra, hero, repDiscount, offer.getCostA().getCount(), estRep);
    }

    /** Price if you had reputation `rep` and no demand surcharge (useful to show what curing would give). */
    public static int priceWithReputation(int base, float mult, int demand, int rep, int heroAmp, int maxStack) {
        int demandExtra = Math.max(0, Mth.floor(base * demand * mult));
        int special = -Mth.floor(rep * mult) - heroDiscount(base, heroAmp);
        return Mth.clamp(base + demandExtra + special, 1, maxStack);
    }

    /** Total villager XP needed to reach the next level (vanilla thresholds 10/70/150/250). */
    public static int xpForNextLevel(int level) {
        return switch (level) {
            case 1 -> 10;
            case 2 -> 70;
            case 3 -> 150;
            case 4 -> 250;
            default -> -1;
        };
    }
}
//?}
