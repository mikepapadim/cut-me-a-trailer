package demo.trailer;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import ai.beestream.jitnn.F;
import ai.beestream.jitnn.Grad;
import ai.beestream.jitnn.Tensor;
import ai.beestream.jitnn.onnx.OnnxModel;
import ai.beestream.jitnn.onnx.OnnxSession;

/** Three networks in jitNN: what is in a still, what a sentence means, and how near things are. Belongs to one thread. */
final class Eye implements AutoCloseable {

    static final int SIDE = 224; // dots of a still, for the network
    static final int TOGETHER = 4; // stills in one run; 16 are not faster, and need 1.5 GB more
    static final int WIDE = 392; // dots of a picture, for the depth
    static final int HIGH = 168;
    private static final float[] MEAN = {0.48145466f, 0.4578275f, 0.40821073f}; // of the pictures that CLIP learned from
    private static final float[] SPREAD = {0.26862954f, 0.26130258f, 0.27577711f};
    private static final float[] DEPTH_MEAN = {0.485f, 0.456f, 0.406f};
    private static final float[] DEPTH_SPREAD = {0.229f, 0.224f, 0.225f};

    private final OnnxSession stills;
    private final OnnxSession sentences;
    private final OnnxSession depth;
    private final Words words;

    Eye(Path vision, Path text, Path tokenizer, Path near) throws IOException {
        words = new Words(tokenizer);
        stills = OnnxSession.load(vision, true);
        sentences = OnnxSession.load(text, false); // in 16 bits its mask overflows, and it says nonsense
        depth = OnnxSession.of(Model.fit(OnnxModel.load(near), WIDE, HIGH), true);
    }

    // tag::eye[]
    /** 512 numbers for each still. Stills and sentences that mean the same get numbers that point the same way. */
    float[] look(byte[] colours) {
        float[] planes = planes(colours, TOGETHER, SIDE * SIDE, MEAN, SPREAD);
        return Grad.inference(() -> {
            Tensor pictures = Tensor.of(planes, TOGETHER, 3, SIDE, SIDE);
            return F.lpNormalize(stills.run(Map.of("pixel_values", pictures)).get("image_embeds"), 2, 1, 1e-6f);
        }).toFloatArray(); // now it all runs, as one GPU plan
    }

    /** The same 512 numbers for a sentence. */
    float[] read(String sentence) {
        int[] pieces = words.numbers(sentence);
        return Grad.inference(() -> F.lpNormalize(sentences.run(Map.of("input_ids", Tensor.of(pieces, 1, Words.LENGTH))).get("text_embeds"), 2, 1, 1e-6f)).toFloatArray();
    }
    // end::eye[]

    float[] read(List<String> all) {
        var numbers = new float[all.size() * Alike.NUMBERS];
        for (int i = 0; i < all.size(); i++) {
            System.arraycopy(read(all.get(i)), 0, numbers, i * Alike.NUMBERS, Alike.NUMBERS);
        }
        return numbers;
    }

    /** How near each dot of a picture is, from 0, the farthest in it, to 255. */
    byte[] near(byte[] colours) {
        float[] planes = planes(colours, 1, WIDE * HIGH, DEPTH_MEAN, DEPTH_SPREAD);
        float[] far = Grad.inference(() -> depth.run(Map.of("pixel_values", Tensor.of(planes, 1, 3, HIGH, WIDE))).get("predicted_depth")).toFloatArray();
        float least = Float.MAX_VALUE;
        float most = -Float.MAX_VALUE;
        for (float f : far) {
            least = Math.min(least, f);
            most = Math.max(most, f);
        }
        float scale = 255 / Math.max(most - least, 1e-6f);
        var near = new byte[far.length];
        for (int i = 0; i < far.length; i++) {
            near[i] = (byte) (int) ((far[i] - least) * scale);
        }
        return near;
    }

    private static float[] planes(byte[] colours, int pictures, int dots, float[] mean, float[] spread) {
        var planes = new float[pictures * 3 * dots];
        IntStream.range(0, pictures * 3).parallel().forEach(plane -> {
            int c = plane % 3;
            int from = plane / 3 * 3 * dots + c;
            for (int i = 0; i < dots; i++) {
                planes[plane * dots + i] = ((colours[from + 3 * i] & 255) / 255f - mean[c]) / spread[c];
            }
        });
        return planes;
    }

    @Override
    public void close() {
        stills.close();
        sentences.close();
        depth.close();
    }
}
