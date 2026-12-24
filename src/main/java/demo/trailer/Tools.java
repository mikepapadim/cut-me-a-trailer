package demo.trailer;

import java.nio.file.Files;
import java.nio.file.Path;

/** Settings that must be made before the first use of the GPU. */
final class Tools {

    private static final Path HOME = Path.of(System.getProperty("user.home"), ".cut-me-a-trailer", "toolkit");

    private Tools() {
    }

    static void settings() {
        set("tornado.device.memory", System.getenv().getOrDefault("GPU_MEMORY", "6GB"));
        // cuBLAS and cuDNN on NVIDIA, MLX on Apple silicon; jitNN's own kernels where they are missing
        set("jitnn.native", "auto");
        // half the memory for the language model; it answers as fast
        set("jitllm.prefill.decodedProjections", "per-chunk");
        if (tiles()) {
            set("tornado.cuda.nvcc", HOME.resolve("bin/nvcc").toString());
        }
    }

    /** CUDA Tile kernels need the newest compiler of NVIDIA, from scripts/install-tile.sh. */
    static boolean tiles() {
        return Files.isExecutable(HOME.resolve("bin/nvcc")) && !Boolean.getBoolean("trailer.noTiles");
    }

    private static void set(String key, String value) {
        System.getProperties().putIfAbsent(key, value);
    }
}
