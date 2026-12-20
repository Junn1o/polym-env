package com.junnio.villager.client.data;

//? if >=1.21.11 {

import java.util.ArrayList;
import java.util.List;

/** What we know about one villager (or wandering trader). */
public class VillagerRecord {
    public String uuid;
    public String kind;          // "villager" or "wandering_trader"
    public String profession;    // e.g. "minecraft:librarian"
    public String professionName;
    public int level;
    public int xp;
    public String dimension;
    public int x, y, z;
    public long seenAtMillis;
    public long seenAtGameTime;
    public String note;
    public List<OfferRecord> offers = new ArrayList<>();
}
//?}
