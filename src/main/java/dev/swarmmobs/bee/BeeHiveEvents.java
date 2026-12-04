package dev.swarmmobs.bee;

import dev.swarmmobs.colony.ColonyPhysicalGrowth;
import dev.swarmmobs.config.SwarmConfig;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * Optional vanilla bee nest/beehive growth. Uses no custom block and
 * never modifies the original block entity occupancy directly.
 */
public final class BeeHiveEvents {
    private static final int GROWTH_INTERVAL_TICKS = 400;
    private static final int SITE_FLOWER_RADIUS = 4;
    private static final java.util.Map<ServerLevel, BeeHiveGrowthMemory> GROWTH_MEMORY =
            new java.util.WeakHashMap<>();
    private BeeHiveEvents() {}

    private record Candidate(BlockPos position, double score, int order) {}
    private record LocalResources(int flowers, int hives) {}

    public static void onEntityTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Bee bee)
                || !(bee.level() instanceof ServerLevel level)
                || !bee.isAlive()
                || !SwarmConfig.ENABLED.get()
                || (!SwarmConfig.BEE_CONNECTED_HIVE_GROWTH_ENABLED.get()
                    && !SwarmConfig.BEE_HONEYCOMB_PRODUCTION_ENABLED.get())
                || !level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) return;

        BlockPos home = bee.getHivePos();
        if (home == null || !level.hasChunkAt(home)
                || !level.isInWorldBounds(home)
                || Math.floorMod(level.getGameTime() + home.asLong(),
                        GROWTH_INTERVAL_TICKS) != 0) return;

        // Only spend simulation time near real players, without chunk tickets.
        boolean observed = level.players().stream().anyMatch(player ->
                !player.isSpectator() && player.distanceToSqr(
                        home.getX() + .5, home.getY() + .5, home.getZ() + .5)
                        <= 48.0 * 48.0);
        if (!observed) return;

        var parentState = level.getBlockState(home);
        boolean natural = parentState.is(Blocks.BEE_NEST);
        boolean crafted = parentState.is(Blocks.BEEHIVE);
        if (!natural && !crafted) return;
        if (SwarmConfig.BEE_COLONY_SHELTER_ENABLED.get()
                && BeeColonyRuntime.alarms(level)
                        .active(home.asLong(), level.getGameTime(),
                                BeeColonyEvents.ALARM_HOLD_TICKS).isPresent()) return;
        if (!(level.getBlockEntity(home) instanceof BeehiveBlockEntity hive)
                || hive.isFireNearby()) return;
        int honey = parentState.getValue(BeehiveBlock.HONEY_LEVEL);
        if (honey != BeehiveBlock.MAX_HONEY_LEVELS) return;
        var action = BeeProductionPolicy.choose(
                SwarmConfig.BEE_CONNECTED_HIVE_GROWTH_ENABLED.get(),
                SwarmConfig.BEE_HONEYCOMB_PRODUCTION_ENABLED.get(),
                hive.getOccupantCount(), BeehiveBlockEntity.MAX_OCCUPANTS,
                honey, BeehiveBlock.MAX_HONEY_LEVELS);
        if (action == BeeProductionPolicy.Action.NONE) return;

        BeeHiveGrowthMemory growthMemory = GROWTH_MEMORY.computeIfAbsent(
                level, unused -> new BeeHiveGrowthMemory());
        if (!growthMemory.claim(home.asLong(), level.getGameTime())) return;
        if (action == BeeProductionPolicy.Action.HONEYCOMB) {
            tryProduceHoneycomb(level, home, parentState);
            return;
        }

        var kind = natural ? ColonyPhysicalGrowth.Kind.BEE_NEST
                : ColonyPhysicalGrowth.Kind.BEEHIVE;
        List<Candidate> candidates = new ArrayList<>();
        Direction facing = parentState.getValue(BeehiveBlock.FACING);
        int order = 0;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos site = home.relative(direction);
            if (!isAvailableSite(level, site)
                    || !BeeHiveGrowthPolicy.entrancesAvailable(
                            site.equals(home.relative(facing)),
                            isOpenEntrance(level, site.relative(facing)))) {
                order++;
                continue;
            }
            LocalResources resources = countLocalResources(level, site, home);
            int threats = Math.min(3, level.getEntitiesOfClass(Monster.class,
                    new AABB(site).inflate(8.0), Monster::isAlive).size());
            double score = BeeHiveGrowthPolicy.expansionSiteScore(
                    new BeeHiveGrowthPolicy.SiteSignals(resources.flowers(), resources.hives(), threats));
            candidates.add(new Candidate(site, score, order++));
        }

        candidates.sort(Comparator.comparingDouble(Candidate::score).reversed()
                .thenComparingInt(Candidate::order));
        for (Candidate candidate : candidates) {
            BlockPos site = candidate.position();
            if (!ColonyPhysicalGrowth.placeOne(level, home, site, kind)) continue;
            // Honey is the construction reserve. The new hive is a normal,
            // EMPTY vanilla block entity, not a cloned inventory.
            int remainingHoney = BeeHiveGrowthPolicy.remainingHoneyAfterGrowth(
                    parentState.getValue(BeehiveBlock.HONEY_LEVEL),
                    BeehiveBlock.MAX_HONEY_LEVELS);
            if (!level.setBlock(home,
                    parentState.setValue(BeehiveBlock.HONEY_LEVEL, remainingHoney),
                    net.minecraft.world.level.block.Block.UPDATE_ALL)) {
                level.removeBlock(site, false);
                return;
            }
            // Let the external bee discover the new home; stored bees remain
            // inside the original hive and are not teleported.
            bee.setHivePos(site);
            return;
        }
    }

    private static void tryProduceHoneycomb(ServerLevel level, BlockPos home,
            net.minecraft.world.level.block.state.BlockState original) {
        BlockPos output = home.relative(original.getValue(BeehiveBlock.FACING));
        if (!isOpenEntrance(level, output)) return;
        // An uncollected output blocks a new batch. No remote storage or chunk tickets.
        if (!level.getEntitiesOfClass(ItemEntity.class, new AABB(output).inflate(1.0),
                item -> item.isAlive() && item.getItem().is(Items.HONEYCOMB)).isEmpty()) return;
        if (!level.getBlockState(home).equals(original)) return;
        var debited = original.setValue(BeehiveBlock.HONEY_LEVEL,
                BeeProductionPolicy.RETAINED_HONEY);
        if (!level.setBlock(home, debited, net.minecraft.world.level.block.Block.UPDATE_ALL))
            return;
        var product = new ItemEntity(level, output.getX() + .5, output.getY() + .25,
                output.getZ() + .5, new ItemStack(Items.HONEYCOMB, 1));
        if (!level.addFreshEntity(product) && level.getBlockState(home).equals(debited)) {
            // Never overwrite a different block placed by another mod.
            level.setBlock(home, original, net.minecraft.world.level.block.Block.UPDATE_ALL);
        }
    }

    private static boolean isAvailableSite(ServerLevel level, BlockPos site) {
        return level.hasChunkAt(site) && level.isInWorldBounds(site)
                && level.getBlockState(site).isAir()
                && level.getFluidState(site).isEmpty()
                && level.getEntities((Entity) null, new AABB(site),
                        entity -> entity.isAlive()).isEmpty();
    }

    private static boolean isOpenEntrance(ServerLevel level, BlockPos pos) {
        return level.isInWorldBounds(pos) && level.hasChunkAt(pos)
                && level.getBlockState(pos).isAir()
                && level.getFluidState(pos).isEmpty();
    }

    /** One loaded-block scan; counts may saturate because the score does too. */
    private static LocalResources countLocalResources(ServerLevel level,
            BlockPos center, BlockPos parent) {
        int flowers = 0;
        int hives = 0;
        for (int dx = -SITE_FLOWER_RADIUS; dx <= SITE_FLOWER_RADIUS; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -SITE_FLOWER_RADIUS; dz <= SITE_FLOWER_RADIUS; dz++) {
                    BlockPos pos = center.offset(dx, dy, dz);
                    if (!level.isInWorldBounds(pos) || !level.hasChunkAt(pos)) continue;
                    var state = level.getBlockState(pos);
                    if (flowers < BeeHiveGrowthPolicy.FLOWER_SCORE_CAP
                            && state.is(net.minecraft.tags.BlockTags.FLOWERS)) flowers++;
                    if (hives < BeeHiveGrowthPolicy.HIVE_SCORE_CAP
                            && !pos.equals(parent)
                            && (state.is(Blocks.BEE_NEST) || state.is(Blocks.BEEHIVE))) hives++;
                    if (flowers >= BeeHiveGrowthPolicy.FLOWER_SCORE_CAP
                            && hives >= BeeHiveGrowthPolicy.HIVE_SCORE_CAP)
                        return new LocalResources(flowers, hives);
                }
            }
        }
        return new LocalResources(flowers, hives);
    }
}
