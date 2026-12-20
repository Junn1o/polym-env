package com.junnio.villager;

//? if >=1.21.11 {
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Network messages between the Villager Helper client and server. */
public final class VillagerNet {
    public static final String NS = "polym-env";
    /** Players only get data about entities this close to them. */
    public static final int MAX_DISTANCE = 64;
    public static final int MAX_VILLAGE_RADIUS = 64;

    private VillagerNet() {}

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> payloadType(String path) {
        return new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(NS, path));
    }

    static void writeOptPos(FriendlyByteBuf buf, Optional<BlockPos> pos) {
        buf.writeBoolean(pos.isPresent());
        pos.ifPresent(buf::writeBlockPos);
    }

    static Optional<BlockPos> readOptPos(FriendlyByteBuf buf) {
        return buf.readBoolean() ? Optional.of(buf.readBlockPos()) : Optional.empty();
    }

    static void writePosList(FriendlyByteBuf buf, List<BlockPos> list) {
        buf.writeVarInt(list.size());
        list.forEach(buf::writeBlockPos);
    }

    static List<BlockPos> readPosList(FriendlyByteBuf buf) {
        int n = Math.min(buf.readVarInt(), 4096);
        List<BlockPos> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(buf.readBlockPos());
        return out;
    }

    // ---------------------------------------------------------------- client -> server

    /** Ask for details about one villager or zombie villager. */
    public record EntityQuery(int entityId) implements CustomPacketPayload {
        public static final Type<EntityQuery> TYPE = payloadType("villager_query");
        public static final StreamCodec<FriendlyByteBuf, EntityQuery> CODEC = StreamCodec.of(
                (buf, p) -> buf.writeVarInt(p.entityId), buf -> new EntityQuery(buf.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Ask for beds, job sites and villagers around the player. */
    public record VillageQuery(int radius) implements CustomPacketPayload {
        public static final Type<VillageQuery> TYPE = payloadType("village_query");
        public static final StreamCodec<FriendlyByteBuf, VillageQuery> CODEC = StreamCodec.of(
                (buf, p) -> buf.writeVarInt(p.radius), buf -> new VillageQuery(buf.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    // ---------------------------------------------------------------- server -> client

    /**
     * Details of one villager. For a zombie villager only {@code conversionTicks} is meaningful.
     * gossip = raw values for the asking player: major_negative, minor_negative, minor_positive, major_positive, trading.
     */
    public record VillagerInfo(int entityId, boolean zombie, int conversionTicks,
                               int foodLevel, int foodInInventory, boolean canBreed, int age, boolean sleeping,
                               List<ItemStack> inventory,
                               Optional<BlockPos> home, boolean homeReachable,
                               Optional<BlockPos> jobSite, boolean jobReachable, Optional<BlockPos> potentialJobSite,
                               int freeBeds, int freeBedsReachable, Optional<BlockPos> nearestReachableFreeBed,
                               Optional<BlockPos> nearestUnreachableFreeBed,
                               int restocksToday, long ticksSinceRestock, int xp, int[] gossip, int reputation,
                               String activity) implements CustomPacketPayload {
        public static final Type<VillagerInfo> TYPE = payloadType("villager_info");
        public static final StreamCodec<RegistryFriendlyByteBuf, VillagerInfo> CODEC = StreamCodec.of(VillagerInfo::write, VillagerInfo::read);

        private static void write(RegistryFriendlyByteBuf buf, VillagerInfo p) {
            buf.writeVarInt(p.entityId);
            buf.writeBoolean(p.zombie);
            buf.writeVarInt(p.conversionTicks);
            buf.writeVarInt(p.foodLevel);
            buf.writeVarInt(p.foodInInventory);
            buf.writeBoolean(p.canBreed);
            buf.writeVarInt(p.age);
            buf.writeBoolean(p.sleeping);
            buf.writeVarInt(p.inventory.size());
            for (ItemStack s : p.inventory) ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, s);
            writeOptPos(buf, p.home);
            buf.writeBoolean(p.homeReachable);
            writeOptPos(buf, p.jobSite);
            buf.writeBoolean(p.jobReachable);
            writeOptPos(buf, p.potentialJobSite);
            buf.writeVarInt(p.freeBeds);
            buf.writeVarInt(p.freeBedsReachable);
            writeOptPos(buf, p.nearestReachableFreeBed);
            writeOptPos(buf, p.nearestUnreachableFreeBed);
            buf.writeVarInt(p.restocksToday);
            buf.writeVarLong(Math.max(0, p.ticksSinceRestock));
            buf.writeVarInt(p.xp);
            for (int i = 0; i < 5; i++) buf.writeVarInt(p.gossip[i]);
            buf.writeVarInt(p.reputation);
            buf.writeUtf(p.activity, 64);
        }

        private static VillagerInfo read(RegistryFriendlyByteBuf buf) {
            int id = buf.readVarInt();
            boolean zombie = buf.readBoolean();
            int conv = buf.readVarInt();
            int food = buf.readVarInt();
            int foodInv = buf.readVarInt();
            boolean canBreed = buf.readBoolean();
            int age = buf.readVarInt();
            boolean sleeping = buf.readBoolean();
            int n = Math.min(buf.readVarInt(), 64);
            List<ItemStack> inv = new ArrayList<>(n);
            for (int i = 0; i < n; i++) inv.add(ItemStack.OPTIONAL_STREAM_CODEC.decode(buf));
            Optional<BlockPos> home = readOptPos(buf);
            boolean homeOk = buf.readBoolean();
            Optional<BlockPos> job = readOptPos(buf);
            boolean jobOk = buf.readBoolean();
            Optional<BlockPos> potential = readOptPos(buf);
            int freeBeds = buf.readVarInt();
            int freeReach = buf.readVarInt();
            Optional<BlockPos> bestBed = readOptPos(buf);
            Optional<BlockPos> badBed = readOptPos(buf);
            int restocks = buf.readVarInt();
            long since = buf.readVarLong();
            int xp = buf.readVarInt();
            int[] gossip = new int[5];
            for (int i = 0; i < 5; i++) gossip[i] = buf.readVarInt();
            int rep = buf.readVarInt();
            String activity = buf.readUtf(64);
            return new VillagerInfo(id, zombie, conv, food, foodInv, canBreed, age, sleeping, inv, home, homeOk, job, jobOk,
                    potential, freeBeds, freeReach, bestBed, badBed, restocks, since, xp, gossip, rep, activity);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** One villager in a village summary. */
    public record VillageEntry(int entityId, boolean baby, int food, boolean canBreed,
                               Optional<BlockPos> home, Optional<BlockPos> jobSite) {
        static void write(FriendlyByteBuf buf, VillageEntry e) {
            buf.writeVarInt(e.entityId);
            buf.writeBoolean(e.baby);
            buf.writeVarInt(e.food);
            buf.writeBoolean(e.canBreed);
            writeOptPos(buf, e.home);
            writeOptPos(buf, e.jobSite);
        }

        static VillageEntry read(FriendlyByteBuf buf) {
            return new VillageEntry(buf.readVarInt(), buf.readBoolean(), buf.readVarInt(), buf.readBoolean(),
                    readOptPos(buf), readOptPos(buf));
        }
    }

    /** A free job site and the profession id it is for. */
    public record JobSite(BlockPos pos, String poiType) {}

    /** Beds, job sites and villagers around the player, straight from the server's POI data. */
    public record VillageInfo(int radius, List<BlockPos> freeBeds, List<BlockPos> claimedBeds,
                              List<JobSite> freeJobSites, int claimedJobSites, List<VillageEntry> villagers,
                              List<int[]> curingZombies) implements CustomPacketPayload {
        public static final Type<VillageInfo> TYPE = payloadType("village_info");
        public static final StreamCodec<FriendlyByteBuf, VillageInfo> CODEC = StreamCodec.of(VillageInfo::write, VillageInfo::read);

        private static void write(FriendlyByteBuf buf, VillageInfo p) {
            buf.writeVarInt(p.radius);
            writePosList(buf, p.freeBeds);
            writePosList(buf, p.claimedBeds);
            buf.writeVarInt(p.freeJobSites.size());
            for (JobSite j : p.freeJobSites) {
                buf.writeBlockPos(j.pos());
                buf.writeUtf(j.poiType(), 128);
            }
            buf.writeVarInt(p.claimedJobSites);
            buf.writeVarInt(p.villagers.size());
            for (VillageEntry e : p.villagers) VillageEntry.write(buf, e);
            buf.writeVarInt(p.curingZombies.size());
            for (int[] z : p.curingZombies) {
                buf.writeVarInt(z[0]);
                buf.writeVarInt(z[1]);
            }
        }

        private static VillageInfo read(FriendlyByteBuf buf) {
            int radius = buf.readVarInt();
            List<BlockPos> free = readPosList(buf);
            List<BlockPos> claimed = readPosList(buf);
            int nj = Math.min(buf.readVarInt(), 4096);
            List<JobSite> jobs = new ArrayList<>(nj);
            for (int i = 0; i < nj; i++) jobs.add(new JobSite(buf.readBlockPos(), buf.readUtf(128)));
            int claimedJobs = buf.readVarInt();
            int nv = Math.min(buf.readVarInt(), 4096);
            List<VillageEntry> vs = new ArrayList<>(nv);
            for (int i = 0; i < nv; i++) vs.add(VillageEntry.read(buf));
            int nz = Math.min(buf.readVarInt(), 4096);
            List<int[]> zs = new ArrayList<>(nz);
            for (int i = 0; i < nz; i++) zs.add(new int[]{buf.readVarInt(), buf.readVarInt()});
            return new VillageInfo(radius, free, claimed, jobs, claimedJobs, vs, zs);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register() {
        PayloadTypeRegistry.playC2S().register(EntityQuery.TYPE, EntityQuery.CODEC);
        PayloadTypeRegistry.playC2S().register(VillageQuery.TYPE, VillageQuery.CODEC);
        PayloadTypeRegistry.playS2C().register(VillagerInfo.TYPE, VillagerInfo.CODEC);
        PayloadTypeRegistry.playS2C().register(VillageInfo.TYPE, VillageInfo.CODEC);
    }
}
//?}
