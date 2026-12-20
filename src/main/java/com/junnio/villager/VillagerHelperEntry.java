package com.junnio.villager;

import net.fabricmc.api.ModInitializer;

/** Common entrypoint of Villager Helper (runs on dedicated servers, singleplayer and clients). */
public class VillagerHelperEntry implements ModInitializer {
    @Override
    public void onInitialize() {
        //? if >=1.21.11 {
        VillagerServer.init();
        //?}
    }
}
