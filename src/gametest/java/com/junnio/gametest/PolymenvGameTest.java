package com.junnio.gametest;

import com.junnio.util.DamageTags;
import com.junnio.util.JunnioConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
//? if >=1.21.11 {
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
//?}
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.level.GameType;
//? if >=1.21.5 {
import net.fabricmc.fabric.api.gametest.v1.GameTest;
//?} else {
/*import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
*///?}

//? if >=1.21.5 {
public class PolymenvGameTest {
//?} else {
/*public class PolymenvGameTest implements FabricGameTest {
*///?}

    //? if >=1.21.5 {
    @GameTest
    //?} else {
    /*@GameTest(template = EMPTY_STRUCTURE)
    *///?}
    public void phantomHasReducedHealth(GameTestHelper helper) {
        Phantom phantom = helper.spawn(EntityType.PHANTOM, 1, 2, 1);
        // The mixin sets 0.5, but MAX_HEALTH is clamped to its attribute minimum of 1.0
        check(phantom.getMaxHealth() == 1.0f, "Phantom max health should be 1.0, was " + phantom.getMaxHealth());
        check(phantom.getHealth() <= 1.0f, "Phantom health should be <= 1.0, was " + phantom.getHealth());
        helper.succeed();
    }

    //? if >=1.21.5 {
    @GameTest
    //?} else {
    /*@GameTest(template = EMPTY_STRUCTURE)
    *///?}
    public void damageTagContainsExpectedTypes(GameTestHelper helper) {
        assertInTag(helper, DamageTypes.PLAYER_ATTACK);
        assertInTag(helper, DamageTypes.MACE_SMASH);
        assertInTag(helper, DamageTypes.ARROW);
        assertInTag(helper, DamageTypes.GENERIC_KILL);
        //? if >=1.21.11 {
        assertInTag(helper, DamageTypes.SPEAR);
        //?}
        check(!isInTag(helper, DamageTypes.FELL_OUT_OF_WORLD), "fell_out_of_world must not be in the tag");
        helper.succeed();
    }

    //? if >=1.21.5 {
    @GameTest
    //?} else {
    /*@GameTest(template = EMPTY_STRUCTURE)
    *///?}
    public void chosenOneIgnoresTaggedDamage(GameTestHelper helper) {
        ServerPlayer player = survivalPlayer(helper);
        player.addTag(JunnioConstants.CHOSEN_ONE_TAG);
        float before = player.getHealth();

        boolean hurt = player.hurtServer(helper.getLevel(), helper.getLevel().damageSources().genericKill(), 5.0f);

        check(!hurt, "hurtServer should return false for tagged damage on a chosen_one player");
        check(player.getHealth() == before, "Health changed from " + before + " to " + player.getHealth());
        helper.succeed();
    }

    //? if >=1.21.5 {
    @GameTest
    //?} else {
    /*@GameTest(template = EMPTY_STRUCTURE)
    *///?}
    public void chosenOneStillTakesUntaggedDamage(GameTestHelper helper) {
        ServerPlayer player = survivalPlayer(helper);
        player.addTag(JunnioConstants.CHOSEN_ONE_TAG);
        float before = player.getHealth();

        player.hurtServer(helper.getLevel(), helper.getLevel().damageSources().fellOutOfWorld(), 5.0f);

        check(player.getHealth() < before, "chosen_one player should still take untagged damage");
        helper.succeed();
    }

    //? if >=1.21.5 {
    @GameTest
    //?} else {
    /*@GameTest(template = EMPTY_STRUCTURE)
    *///?}
    public void normalPlayerTakesTaggedDamage(GameTestHelper helper) {
        ServerPlayer player = survivalPlayer(helper);
        float before = player.getHealth();

        player.hurtServer(helper.getLevel(), helper.getLevel().damageSources().genericKill(), 5.0f);

        check(player.getHealth() < before, "Player without chosen_one tag should take tagged damage");
        helper.succeed();
    }

    //? if >=1.21.11 {
    @GameTest
    public void chestSearchFindsItems(GameTestHelper helper) {
        // single chest: 5 diamonds directly + 7 inside a shulker box
        net.minecraft.core.BlockPos single = new net.minecraft.core.BlockPos(0, 1, 0);
        helper.setBlock(single, net.minecraft.world.level.block.Blocks.CHEST);
        net.minecraft.world.Container chest = (net.minecraft.world.Container) helper.getBlockEntity(single, net.minecraft.world.level.block.entity.BlockEntity.class);
        chest.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 5));
        net.minecraft.world.item.ItemStack shulker = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SHULKER_BOX);
        shulker.set(net.minecraft.core.component.DataComponents.CONTAINER,
                net.minecraft.world.item.component.ItemContainerContents.fromItems(java.util.List.of(
                        new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 7))));
        chest.setItem(1, shulker);

        // double chest: 2 + 3 diamonds, reported once
        net.minecraft.world.level.block.state.BlockState leftState = net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState()
                .setValue(net.minecraft.world.level.block.ChestBlock.FACING, net.minecraft.core.Direction.NORTH)
                .setValue(net.minecraft.world.level.block.ChestBlock.TYPE, net.minecraft.world.level.block.state.properties.ChestType.LEFT);
        net.minecraft.core.BlockPos leftPos = new net.minecraft.core.BlockPos(0, 1, 2);
        net.minecraft.core.BlockPos rightPos = leftPos.relative(net.minecraft.world.level.block.ChestBlock.getConnectedDirection(leftState));
        helper.setBlock(leftPos, leftState);
        helper.setBlock(rightPos, leftState.setValue(net.minecraft.world.level.block.ChestBlock.TYPE, net.minecraft.world.level.block.state.properties.ChestType.RIGHT));
        ((net.minecraft.world.Container) helper.getBlockEntity(leftPos, net.minecraft.world.level.block.entity.BlockEntity.class))
                .setItem(3, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 2));
        ((net.minecraft.world.Container) helper.getBlockEntity(rightPos, net.minecraft.world.level.block.entity.BlockEntity.class))
                .setItem(4, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 3));

        // barrel with other items: not reported
        net.minecraft.core.BlockPos barrel = new net.minecraft.core.BlockPos(2, 1, 0);
        helper.setBlock(barrel, net.minecraft.world.level.block.Blocks.BARREL);
        ((net.minecraft.world.Container) helper.getBlockEntity(barrel, net.minecraft.world.level.block.entity.BlockEntity.class))
                .setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIRT, 64));

        // unopened loot chest: skipped and its loot must not be rolled
        net.minecraft.core.BlockPos lootPos = new net.minecraft.core.BlockPos(2, 1, 2);
        helper.setBlock(lootPos, net.minecraft.world.level.block.Blocks.CHEST);
        net.minecraft.world.RandomizableContainer loot = (net.minecraft.world.RandomizableContainer)
                helper.getBlockEntity(lootPos, net.minecraft.world.level.block.entity.BlockEntity.class);
        loot.setLootTable(net.minecraft.world.level.storage.loot.BuiltInLootTables.SIMPLE_DUNGEON);

        com.junnio.search.SearchJob job = new com.junnio.search.SearchJob(helper.getLevel(),
                helper.absolutePos(new net.minecraft.core.BlockPos(1, 1, 1)), 4,
                java.util.Set.of(net.minecraft.world.item.Items.DIAMOND));
        int steps = 0;
        while (!job.step(System.nanoTime() + 1_000_000L)) {
            check(++steps < 10_000, "search did not finish");
        }
        java.util.List<com.junnio.search.SearchHit> hits = job.hits();
        check(hits.size() == 2, "expected 2 hits, got " + hits);
        com.junnio.search.SearchHit singleHit = hits.stream().filter(h -> h.pos().equals(helper.absolutePos(single))).findFirst()
                .orElseThrow(() -> new IllegalStateException("single chest not found in " + hits));
        check(singleHit.count() == 5 && singleHit.nested() == 7, "single chest counts wrong: " + singleHit);
        check(singleHit.other().isEmpty(), "single chest should have no second half");
        com.junnio.search.SearchHit doubleHit = hits.stream().filter(h -> h.other().isPresent()).findFirst()
                .orElseThrow(() -> new IllegalStateException("double chest not found in " + hits));
        check(doubleHit.count() == 5, "double chest should count both halves: " + doubleHit);
        check(loot.getLootTable() != null, "search must not roll the loot of an unopened chest");
        check(job.scanned() == 4, "expected 4 containers checked (loot chest skipped), got " + job.scanned());
        helper.succeed();
    }
    //?}

    private static ServerPlayer survivalPlayer(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        // Players are invulnerable until the client reports it has loaded the world
        //? if >=1.21.11 {
        player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        //?} else {
        /*player.setClientLoaded(true);
        *///?}
        return player;
    }

    private static boolean isInTag(GameTestHelper helper, ResourceKey<DamageType> key) {
        return helper.getLevel().registryAccess()
                .lookupOrThrow(Registries.DAMAGE_TYPE)
                .getOrThrow(key)
                .is(DamageTags.INVULN_FOR_MY_PLAYER);
    }

    private static void assertInTag(GameTestHelper helper, ResourceKey<DamageType> key) {
        check(isInTag(helper, key), key + " should be in " + DamageTags.INVULN_FOR_MY_PLAYER.location());
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }
}
