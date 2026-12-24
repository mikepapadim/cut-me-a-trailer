package demo.trailer;

import uk.ac.manchester.tornado.api.GridScheduler;
import uk.ac.manchester.tornado.api.KernelContext;
import uk.ac.manchester.tornado.api.TaskGraph;
import uk.ac.manchester.tornado.api.WorkerGrid2D;
import uk.ac.manchester.tornado.api.tile.DType;
import uk.ac.manchester.tornado.api.tile.PartitionView;
import uk.ac.manchester.tornado.api.tile.Tile;
import uk.ac.manchester.tornado.api.tile.TileContext;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;
import uk.ac.manchester.tornado.api.types.arrays.HalfFloatArray;
import uk.ac.manchester.tornado.cublas.CuBlas;
import uk.ac.manchester.tornado.cublas.enums.CuBlasOperation;
import uk.ac.manchester.tornado.mlx.Mlx;

/** How alike every two stills of the film are: 2,048 x 2,048 products of 512 numbers each. */
final class Alike {

    static final int STILLS = 2048;
    static final int NUMBERS = 512; // that the network says about a still
    private static final int SIDE = 64; // of a tile
    private static final int BLOCK = 32; // of the plain kernel

    /** Who multiplies. All give the same answer; which one is fastest depends on the GPU. */
    enum Way {
        TILE("a CUDA Tile kernel in Java"), CUBLAS("cuBLAS"), MLX("MLX"), KERNEL("a plain Java kernel");

        final String words;

        Way(String words) {
            this.words = words;
        }
    }

    private Alike() {
    }

    // tag::tile[]
    /** CUDA Tile: one block makes 64 x 64 answers at once, on the tensor cores. */
    static void tile(TileContext tiles, HalfFloatArray seen, FloatArray alike) {
        PartitionView in = tiles.partition(tiles.view(seen, STILLS, NUMBERS), SIDE, SIDE);
        PartitionView out = tiles.partition(tiles.view(alike, STILLS, STILLS), SIDE, SIDE);
        Tile sum = tiles.zeros(DType.F32, SIDE, SIDE);
        for (int part = 0; part < NUMBERS / SIDE; part++) {
            sum = tiles.mma(in.load(tiles.bidY(), part), tiles.transpose(in.load(tiles.bidX(), part)), sum);
        }
        out.store(sum, tiles.bidY(), tiles.bidX());
    }
    // end::tile[]

    // tag::kernel[]
    /** The same for any GPU: 32 x 32 threads share 32 rows and 32 columns in fast memory. */
    static void kernel(KernelContext gpu, FloatArray seen, FloatArray alike) {
        float[] rows = gpu.allocateFloatLocalArray(BLOCK * BLOCK);
        float[] columns = gpu.allocateFloatLocalArray(BLOCK * BLOCK);
        int x = gpu.localIdx;
        int y = gpu.localIdy;
        int row = gpu.groupIdy * BLOCK + y;
        int column = gpu.groupIdx * BLOCK + y;
        float sum = 0;
        for (int part = 0; part < NUMBERS; part += BLOCK) {
            rows[y * BLOCK + x] = seen.get(row * NUMBERS + part + x);
            columns[y * BLOCK + x] = seen.get(column * NUMBERS + part + x);
            gpu.localBarrier();
            for (int i = 0; i < BLOCK; i++) {
                sum += rows[y * BLOCK + i] * columns[x * BLOCK + i];
            }
            gpu.localBarrier();
        }
        alike.set(gpu.globalIdy * STILLS + gpu.globalIdx, sum);
    }
    // end::kernel[]

    /** Adds the product to a graph, and says how to split it if it is a kernel. {@code half} is the same as {@code seen} in 16 bits, for the tiles only. */
    static void add(TaskGraph graph, GridScheduler grids, String id, Way way, KernelContext context, FloatArray seen, HalfFloatArray half, FloatArray alike) {
        String task = graph.getTaskGraphName() + "." + id;
        switch (way) {
            case TILE -> {
                graph.task(id, Alike::tile, new TileContext(), half, alike);
                var grid = new WorkerGrid2D(STILLS / SIDE, STILLS / SIDE);
                grid.setLocalWork(1, 1, 1);
                grids.addWorkerGrid(task, grid);
            }
            // cuBLAS counts by columns: what is a row here is a column there
            case CUBLAS -> graph.libraryTask(id, CuBlas::cublasSgemmTF32, CuBlasOperation.CUBLAS_OP_T.operation(), CuBlasOperation.CUBLAS_OP_N.operation(),
                    STILLS, STILLS, NUMBERS, 1f, seen, NUMBERS, seen, NUMBERS, 0f, alike, STILLS);
            case MLX -> graph.libraryTask(id, Mlx::matmulTransposed, seen, seen, alike, STILLS, NUMBERS, STILLS);
            case KERNEL -> {
                graph.task(id, Alike::kernel, context, seen, alike);
                var grid = new WorkerGrid2D(STILLS, STILLS);
                grid.setLocalWork(BLOCK, BLOCK, 1);
                grids.addWorkerGrid(task, grid);
            }
        }
    }
}
