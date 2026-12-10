package br.com.fabiano.villagecommander.world;

import br.com.fabiano.villagecommander.entity.WorkerTask;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.List;

/** Deterministic server/client blueprint; only the server creates jobs. */
public enum BuildingPlan {
    CABIN("Cabana", 5, 5, 5),
    BARN("Celeiro", 7, 5, 5),
    SMITHY("Ferraria", 5, 5, 5),
    LUMBER_HUT("Cabana de Lenhador", 5, 5, 5),
    FIELD("Campo Agrícola", 7, 7, 2),
    MINE("Mina", 7, 7, 5);

    public final String title;
    public final int width, depth, height;

    BuildingPlan(String title, int width, int depth, int height) {
        this.title = title;
        this.width = width;
        this.depth = depth;
        this.height = height;
    }

    public BuildingPlan next() { return values()[(ordinal() + 1) % values().length]; }

    public int rotatedWidth(int rotation) { return (rotation & 1) == 0 ? width : depth; }
    public int rotatedDepth(int rotation) { return (rotation & 1) == 0 ? depth : width; }

    /** The anchor is the north-west corner of the rotated footprint. */
    public BlockPos at(BlockPos base, int x, int y, int z, int rotation) {
        switch (rotation & 3) {
            case 1: return base.add(depth - 1 - z, y, x);
            case 2: return base.add(width - 1 - x, y, depth - 1 - z);
            case 3: return base.add(z, y, width - 1 - x);
            default: return base.add(x, y, z);
        }
    }

    public List<WorkerTask> jobs(BlockPos base) { return jobs(base, 0); }
    public List<WorkerTask> jobs(BlockPos base, int rotation) {
        return StructureBlueprint.of(this).jobs(base, rotation);
    }

    /** Kept only as a migration reference for structures already ordered in 0.5. */
    private List<WorkerTask> legacyJobs(BlockPos base, int rotation) {
        List<WorkerTask> result = new ArrayList<>();
        for (int dx = 0; dx < width; dx++) for (int dz = 0; dz < depth; dz++)
            for (int dy = 0; dy < height; dy++) {
                if (this == FIELD) {
                    if (dy == 0 && (dx == 0 || dz == 0 || dx == width - 1 || dz == depth - 1))
                        result.add(new WorkerTask(WorkerTask.Kind.BUILD_PLANK, at(base, dx, dy, dz, rotation), base));
                    continue;
                }
                boolean floor = dy == 0, roof = dy == height - 1;
                boolean corner = (dx == 0 || dx == width - 1) && (dz == 0 || dz == depth - 1);
                boolean wall = (dx == 0 || dx == width - 1 || dz == 0 || dz == depth - 1) && dy < height - 1;
                boolean doorway = dz == 0 && dx == width / 2 && (dy == 1 || dy == 2);
                // Keep the center stairs open for access to the mine chamber.
                if (this == MINE && dy == 0 && dx == 3 && dz <= 4) continue;
                WorkerTask.Kind kind;
                if (this == BARN && dy == 1 && dz == 2 && (dx == 2 || dx == 4))
                    kind = WorkerTask.Kind.BUILD_CHEST;
                else if (this == SMITHY && dy == 1 && dx == 2 && dz == 3)
                    kind = WorkerTask.Kind.BUILD_FURNACE;
                else if (corner && dy >= 1 && dy < height - 1)
                    kind = WorkerTask.Kind.BUILD_LOG;
                else if (floor || roof || wall && !doorway)
                    kind = WorkerTask.Kind.BUILD_PLANK;
                else continue;
                result.add(new WorkerTask(kind, at(base, dx, dy, dz, rotation), base));
            }
        return result;
    }
}
