package com.junnio.villager.client;

//? if >=1.21.11 {

import com.mojang.blaze3d.platform.InputConstants;
import com.junnio.villager.client.data.BedStore;
import com.junnio.villager.client.data.TradeStore;
import com.junnio.villager.client.ui.HelperScreen;
import com.junnio.villager.client.ui.HudOverlay;
import com.junnio.villager.client.ui.TradeOverlay;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.client.player.ClientPlayerBlockBreakEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Client side of Villager Helper. Started from {@link VillagerHelperClientEntry}. */
public final class VillagerClient {
    public static final String MOD_ID = "polym-env";
    /** Namespace for our own ids (keys, HUD layer, translations). */
    public static final String NS = "villagerhelper";
    public static final Logger LOG = LoggerFactory.getLogger("Villager Helper");

    private static KeyMapping toggleHudKey;
    private static KeyMapping scanKey;
    private static KeyMapping openKey;
    private static KeyMapping opacityKey;
    private static KeyMapping replantKey;
    private static KeyMapping pathKey;

    public static KeyMapping openKey() { return openKey; }
    public static KeyMapping opacityKey() { return opacityKey; }
    public static KeyMapping hudKey() { return toggleHudKey; }
    public static KeyMapping replantKey() { return replantKey; }
    public static KeyMapping pathKey() { return pathKey; }

    public static void toggleReplant(net.minecraft.client.Minecraft mc) {
        Config.get().autoReplant = !Config.get().autoReplant;
        Config.save();
        if (mc.player != null) {
            mc.player.displayClientMessage(Component.translatable("villagerhelper.cmd.toggle.replant",
                    Component.translatable(Config.get().autoReplant ? "options.on" : "options.off")), true);
        }
    }

    private VillagerClient() {}

    public static void init() {
        Config.load();
        ServerLink.init();

        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(NS, "main"));
        toggleHudKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.villagerhelper.toggle_hud",
                InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, category));
        openKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.villagerhelper.open",
                InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, category));
        opacityKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.villagerhelper.opacity",
                InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, category));
        replantKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.villagerhelper.replant",
                InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, category));
        pathKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.villagerhelper.path",
                InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, category));
        scanKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.villagerhelper.scan",
                InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, category));

        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide()) TradeCapture.onInteract(entity);
            return InteractionResult.PASS;
        });

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (toggleHudKey.consumeClick()) {
                Config.get().hudEnabled = !Config.get().hudEnabled;
                Config.save();
                if (mc.player != null) {
                    mc.player.displayClientMessage(Component.translatable("villagerhelper.cmd.toggle.hud",
                            Component.translatable(Config.get().hudEnabled ? "options.on" : "options.off")), true);
                }
            }
            while (scanKey.consumeClick()) VillageScanner.scanAndReport(mc);
            while (openKey.consumeClick()) {
                if (mc.screen == null) mc.setScreen(new HelperScreen());
            }
            while (replantKey.consumeClick()) toggleReplant(mc);
            AutoReplant.tick(mc);
            while (pathKey.consumeClick()) PathSim.checkLookedAt(mc);
            PathSim.tick(mc);
            ServerLink.tick(mc);
            while (opacityKey.consumeClick()) {
                Config.get().cycleOpacity();
                if (mc.player != null) {
                    mc.player.displayClientMessage(Component.translatable("villagerhelper.opacity",
                            Math.round(Config.get().opacity() * 100)), true);
                }
            }
            TradeCapture.tick(mc);
            CureTracker.tick(mc);
            BedStore.tick(mc);
        });

        AttackBlockCallback.EVENT.register((player, level, hand, pos, dir) ->
                level.isClientSide() && AutoReplant.shouldBlockAttack(level, pos) ? InteractionResult.FAIL : InteractionResult.PASS);
        ClientPlayerBlockBreakEvents.AFTER.register((level, player, pos, state) -> AutoReplant.onBroken(level, pos, state));

        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (screen instanceof MerchantScreen) {
                ScreenEvents.afterRender(screen).register((s, g, mx, my, delta) -> TradeOverlay.render(s, g));
            }
        });

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(NS, "hud"), HudOverlay::render);

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> Commands.register(dispatcher));

        ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> { TradeStore.unload(); BedStore.unload(); });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> { TradeStore.unload(); BedStore.unload(); });
    }
}
//?}
