package com.junnio;

import net.fabricmc.api.ModInitializer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Polymenv implements ModInitializer {
	public static final String MOD_ID = "polym-env";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		LOGGER.info("Hello Fabric world!");
		//? if >=1.21.11 {
		com.junnio.search.ChestSearch.init();
		//?}
	}
}