package demo.trailer;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.function.DoubleConsumer;

/** What is downloaded once: the networks and the films. Every file is pinned by its SHA-256. */
enum Files {

    VISION("clip-vision_model.onnx", "https://huggingface.co/Xenova/clip-vit-base-patch16/resolve/342fdf2f67aded64d138ff074745fb4a5d2bba5f/onnx/vision_model.onnx", 345_060_583,
            "b5170b47c0ecc667c9af5b42ed460c341377706d1466d177798c65fe49ea1e6b"),
    TEXT("clip-text_model.onnx", "https://huggingface.co/Xenova/clip-vit-base-patch16/resolve/342fdf2f67aded64d138ff074745fb4a5d2bba5f/onnx/text_model.onnx", 254_058_553,
            "19f40c7988af119fc50dabfe8015da8595c0372000e2c1f1a6289e35930577aa"),
    TOKENIZER("tokenizer.json", "https://huggingface.co/Xenova/clip-vit-base-patch16/resolve/342fdf2f67aded64d138ff074745fb4a5d2bba5f/tokenizer.json", 2_224_081,
            "72ed5c96db5729294468543e4bc75fce14ca63f58e37300290189ba1c1e52b85"),
    DEPTH("depth-anything-v2-small.onnx", "https://huggingface.co/onnx-community/depth-anything-v2-small/resolve/4472b7362082ad9968fee890ca0f1e5aca36b93d/onnx/model.onnx", 99_060_839,
            "afb6a5c28f3b6bf1618c6e43f02073ef9dfdc70e937502d51603e57b0a1df10c"),
    VOICE("inflect-micro-v2-q8_0.gguf", "https://huggingface.co/remixerdec/Inflect-Micro-v2-GGUF/resolve/d14e70b97e2a71f638822f4b44a586524274e9c7/inflect_micro_v2_q8_0.gguf", 10_006_816,
            "49a375e16871a97a13742e17285030de2aef7f2bb6e683f191da2b8268775039"),
    LEXICON("inflect-lexicon.bin", "https://huggingface.co/remixerdec/Inflect-Micro-v2-GGUF/resolve/d14e70b97e2a71f638822f4b44a586524274e9c7/lexicon.bin", 1_557_020,
            "6d11c042231709d27a71b2e12d59d694b63dbfba66e5fe8652a1b21ecc952329"),
    SPRITE_FRIGHT("sprite-fright.webm", "https://upload.wikimedia.org/wikipedia/commons/7/76/Sprite_Fright_-_Blender_Open_Movie-full_movie.webm", 158_621_642,
            "e2e14a119cba5e7522a2e72e3b6c10807954dafd4a2920d43f33c97674f089fe"),
    SINTEL("sintel.webm", "https://upload.wikimedia.org/wikipedia/commons/transcoded/f/f1/Sintel_movie_4K.webm/Sintel_movie_4K.webm.1080p.vp9.webm", 253_111_686,
            "4e9d9ad4b69d4295fd8c88da3942ea9dccff7f2b4761d568d18857e73fed3f22");

    private static final Path FOLDER = Path.of(System.getenv().getOrDefault("TRAILER_FOLDER", Path.of(System.getProperty("user.home"), ".cache", "cut-me-a-trailer").toString()));

    private final String name;
    private final URI from;
    private final long size;
    private final String sha256;

    Files(String name, String from, long size, String sha256) {
        this.name = name;
        this.from = URI.create(from);
        this.size = size;
        this.sha256 = sha256;
    }

    Path path() {
        return FOLDER.resolve(name);
    }

    boolean there() {
        try {
            return java.nio.file.Files.size(path()) == size;
        } catch (IOException e) {
            return false;
        }
    }

    /** @param progress hears how much of the file is there, from 0 to 1. An interrupted download continues. */
    synchronized Path get(DoubleConsumer progress) throws IOException, InterruptedException {
        Path file = path();
        if (there()) {
            return file;
        }
        java.nio.file.Files.createDirectories(FOLDER);
        Path part = file.resolveSibling(name + ".part");
        long have = java.nio.file.Files.exists(part) ? java.nio.file.Files.size(part) : 0;
        if (have >= size) {
            java.nio.file.Files.delete(part);
            have = 0;
        }
        try (var client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build()) {
            var request = HttpRequest.newBuilder(from).header("Range", "bytes=" + have + "-").header("User-Agent", "cut-me-a-trailer/1.0").build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() != 206 && response.statusCode() != 200) {
                throw new IOException(name + " could not be downloaded: HTTP " + response.statusCode());
            }
            have = response.statusCode() == 206 ? have : 0;
            try (InputStream in = response.body();
                    var out = java.nio.file.Files.newOutputStream(part, StandardOpenOption.CREATE, have > 0 ? StandardOpenOption.APPEND : StandardOpenOption.TRUNCATE_EXISTING)) {
                var buffer = new byte[1 << 16];
                for (int n = in.read(buffer); n >= 0; n = in.read(buffer)) {
                    out.write(buffer, 0, n);
                    have += n;
                    progress.accept((double) have / size);
                }
            }
        }
        if (!sha256.equals(sha256(part))) {
            java.nio.file.Files.delete(part);
            throw new IOException("the download of " + name + " is damaged, or the file has changed; start again");
        }
        java.nio.file.Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
        return file;
    }

    private static String sha256(Path file) throws IOException {
        try (var in = java.nio.file.Files.newInputStream(file)) {
            var digest = MessageDigest.getInstance("SHA-256");
            var buffer = new byte[1 << 16];
            for (int n = in.read(buffer); n >= 0; n = in.read(buffer)) {
                digest.update(buffer, 0, n);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
