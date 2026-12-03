package com.seaweed.grandatlas.world;

import com.seaweed.grandatlas.core.AtlasCore;
import com.seaweed.grandatlas.core.Floor;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Keeps Grand Atlas's own features off the void round a bounded floor (core/Floor, docs/FLOOR_API.md).
 *
 * <p>The features place what the terrain core planned: the underground's lakes and flooded caves
 * (world/DeepWater), the deep network's dressing (world/DeepDetail) and the rest. The core plans those
 * for an endless world, so near the rim and under the underside they would set water and rock in open
 * air (the floor check, 2026-12-02: river water and deepslate hanging under the island and past its
 * rim). Rather than teach each feature about floors, a feature near the rim or over a shallow underside
 * is handed the level through this guard, which drops every block set
 * <ul>
 *   <li>past the rim (except a tree's leaves and logs leaning a few blocks out over it);</li>
 *   <li>under the underside.</li>
 * </ul>
 * A fluid set inside the island but in the solid shell over the underside ({@link Floor#SHELL}) or
 * within a few blocks of the rim becomes rock instead, so the rest of its water stays shut in.
 * Only for bounded floors and only for chunks it can matter in; an ordinary world never sees it.
 */
final class FloorGuard implements InvocationHandler {
    private final WorldGenLevel level;
    private final Floor floor;
    private int lastX = Integer.MIN_VALUE, lastZ = Integer.MIN_VALUE;
    private double lastEdge, lastUnder;

    private FloorGuard(WorldGenLevel level, Floor floor) {
        this.level = level;
        this.floor = floor;
    }

    /** The level as a feature at {@code origin} should see it: guarded if the floor's edge or underside is in reach. */
    static WorldGenLevel wrap(WorldGenLevel level, AtlasCore core, BlockPos origin) {
        Floor floor = core.floor();
        if (!floor.bounded()) return level;
        int x0 = (origin.getX() & ~15) - 16, z0 = (origin.getZ() & ~15) - 16;
        boolean needed = false;
        for (int k = 0; k < 9 && !needed; k++) {
            double x = x0 + (k % 3) * 24, z = z0 + (k / 3) * 24;
            if (floor.edge(x, z) < floor.reach() + 48 || floor.underside(x, z) > AtlasCore.MIN_Y - 24) needed = true;
        }
        if (!needed) return level;
        return (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(), new Class<?>[] {WorldGenLevel.class},
                new FloorGuard(level, floor));
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
        if (args != null && args.length >= 3 && method.getName().equals("setBlock") && args[0] instanceof BlockPos pos
                && args[1] instanceof BlockState state) {
            int verdict = verdict(pos, state);
            if (verdict == DROP) return false;
            if (verdict == SEAL) {
                // A fluid inside the island but too near its underside or rim: rock instead, so the rest of
                // that water stays shut in rather than standing open where this block would have been.
                Object[] sealed = args.clone();
                sealed[1] = (pos.getY() < 0 ? Blocks.DEEPSLATE : Blocks.STONE).defaultBlockState();
                return method.invoke(level, sealed);
            }
        }
        try {
            return method.invoke(level, args);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    private static final int SET = 0, DROP = 1, SEAL = 2;

    private int verdict(BlockPos pos, BlockState state) {
        int x = pos.getX(), z = pos.getZ();
        if (x != lastX || z != lastZ) {
            lastX = x;
            lastZ = z;
            lastEdge = floor.edge(x + 0.5, z + 0.5);
            lastUnder = lastEdge < 0 ? Double.POSITIVE_INFINITY : floor.underside(x + 0.5, z + 0.5);
        }
        boolean fluid = !state.getFluidState().isEmpty();
        int y = pos.getY();
        if (lastEdge < 0) {
            // Past the rim only a tree by the edge may lean out a little; no rock, no water.
            return !fluid && lastEdge > -12 && y > floor.rimY() && (state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS)) ? SET : DROP;
        }
        if (y < lastUnder) return DROP;
        if (fluid && (lastEdge < 6 || y < lastUnder + Floor.SHELL + 2)) return SEAL;
        return SET;
    }
}
