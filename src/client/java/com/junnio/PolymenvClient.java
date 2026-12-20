package com.junnio;

import net.fabricmc.api.ClientModInitializer;

public class PolymenvClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		// This entrypoint is suitable for setting up client-specific logic, such as rendering.
		//? if >=1.21.11 {
		com.junnio.search.client.ChestSearchClient.init();
		//?}
	}
}