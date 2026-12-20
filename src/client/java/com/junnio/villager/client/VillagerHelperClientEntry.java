package com.junnio.villager.client;

import net.fabricmc.api.ClientModInitializer;

/** Client entrypoint of Villager Helper. */
public class VillagerHelperClientEntry implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        //? if >=1.21.11 {
        VillagerClient.init();
        //?}
    }
}
