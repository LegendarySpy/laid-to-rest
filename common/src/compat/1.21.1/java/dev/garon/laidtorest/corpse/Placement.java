package dev.garon.laidtorest.corpse;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Bounded search of already-loaded terrain for a spot where the body's box fits. Never edits blocks. */
public final class Placement {
    private static final int MAX_PROBES = 64;
    private static final int[][] RING = {
        {1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1},
        {2, 0}, {-2, 0}, {0, 2}, {0, -2}, {2, 1}, {2, -1}, {-2, 1}, {-2, -1}, {1, 2}, {-1, 2}, {1, -2}, {-1, -2}
    };
    private static final double[] LIFTS = {0.0, 0.5, 1.0, -0.5};

    public record Result(Vec3 pos, boolean tight, boolean moved) {
    }

    private Placement() {
    }

    public static @Nullable Result find(ServerLevel level, Vec3 deathPos, @Nullable BlockPos lastSafe) {
        boolean voided = deathPos.y < level.getMinBuildHeight() + 1 || level.isOutsideBuildHeight(BlockPos.containing(deathPos));
        if (!voided) {
            int probes = 0;
            Result r = probe(level, deathPos);
            if (r != null) {
                return r;
            }
            for (double lift : LIFTS) {
                for (int[] off : RING) {
                    if (++probes > MAX_PROBES) {
                        break;
                    }
                    Vec3 c = new Vec3(Math.floor(deathPos.x) + off[0] + 0.5, deathPos.y + lift, Math.floor(deathPos.z) + off[1] + 0.5);
                    r = probe(level, c);
                    if (r != null) {
                        return new Result(r.pos, r.tight, true);
                    }
                }
            }
        }
        if (lastSafe != null && level.isLoaded(lastSafe)) {
            Result r = probe(level, Vec3.atBottomCenterOf(lastSafe));
            if (r != null) {
                return new Result(r.pos, r.tight, true);
            }
        }
        // No clear spot: keep the body where the player died rather than lose the projection; it is clipped but reachable.
        return voided ? null : new Result(deathPos, true, false);
    }

    private static @Nullable Result probe(ServerLevel level, Vec3 pos) {
        BlockPos block = BlockPos.containing(pos);
        if (!level.isLoaded(block) || level.isOutsideBuildHeight(block)) {
            return null;
        }
        AABB box = CorpseEntity.boxAt(pos);
        if (!level.noCollision(box)) {
            for (double up = 0.125; up <= 0.75; up += 0.125) {
                AABB lifted = box.move(0, up, 0);
                if (level.noCollision(lifted)) {
                    return new Result(pos.add(0, up, 0), !level.noCollision(lifted.expandTowards(0, 0.6, 0)), false);
                }
            }
            return null;
        }
        return new Result(pos, !level.noCollision(box.expandTowards(0, 0.6, 0)), false);
    }
}
