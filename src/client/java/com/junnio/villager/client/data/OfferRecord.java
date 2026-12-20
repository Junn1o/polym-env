package com.junnio.villager.client.data;

//? if >=1.21.11 {

import java.util.ArrayList;
import java.util.List;

/** Snapshot of one trade offer as the client saw it. */
public class OfferRecord {
    public String resultId;
    public String resultName;
    public int resultCount;
    public String costAId;
    public int costABase;
    public int costAFinal;
    public String costBId;
    public int costBCount;
    public int uses;
    public int maxUses;
    public int demand;
    public float priceMultiplier;
    public int specialPriceDiff;
    public int xp;
    /** Enchantments on the result (enchanted books), e.g. "minecraft:mending 1". */
    public List<String> enchants = new ArrayList<>();
    /** Translated enchantment names with level, for display. */
    public List<String> enchantNames = new ArrayList<>();

    public boolean outOfStock() {
        return uses >= maxUses;
    }
}
//?}
