package demo.trailer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Cuts a sentence into the pieces that CLIP learned, byte-pair encoding, as its own tokenizer does. */
final class Words {

    static final int LENGTH = 77; // pieces that the network reads
    private static final int START = 49406;
    private static final int END = 49407;
    private static final Pattern PIECE = Pattern.compile("'s|'t|'re|'ve|'m|'ll|'d|\\p{L}+|\\p{N}|[^\\s\\p{L}\\p{N}]+");

    private final Map<String, Integer> numbers = new HashMap<>();
    private final Map<String, Integer> ranks = new HashMap<>();
    private final String[] letters = new String[256];

    Words(Path tokenizer) throws IOException {
        JsonNode model = new ObjectMapper().readTree(tokenizer.toFile()).get("model");
        model.get("vocab").properties().forEach(e -> numbers.put(e.getKey(), e.getValue().asInt()));
        for (JsonNode merge : model.get("merges")) {
            ranks.put(merge.isArray() ? merge.get(0).asText() + " " + merge.get(1).asText() : merge.asText(), ranks.size());
        }
        int extra = 0;
        for (int b = 0; b < 256; b++) { // every byte gets a letter that can be seen
            boolean seen = b >= '!' && b <= '~' || b >= 0xa1 && b <= 0xac || b >= 0xae;
            letters[b] = String.valueOf((char) (seen ? b : 256 + extra++));
        }
    }

    /** Always {@link #LENGTH} numbers, filled up with the end sign, so that the GPU needs only one plan. */
    int[] numbers(String sentence) {
        int[] all = new int[LENGTH];
        Arrays.fill(all, END);
        all[0] = START;
        int at = 1;
        var pieces = PIECE.matcher(sentence.strip().toLowerCase(Locale.ROOT));
        while (pieces.find()) {
            for (String part : merge(pieces.group())) {
                if (at == LENGTH - 1) {
                    return all;
                }
                all[at++] = numbers.getOrDefault(part, END);
            }
        }
        return all;
    }

    private List<String> merge(String word) {
        var parts = new ArrayList<String>();
        for (byte b : word.getBytes(StandardCharsets.UTF_8)) {
            parts.add(letters[b & 255]);
        }
        parts.set(parts.size() - 1, parts.getLast() + "</w>");
        while (parts.size() > 1) {
            int best = -1;
            int rank = Integer.MAX_VALUE;
            for (int i = 0; i + 1 < parts.size(); i++) {
                int r = ranks.getOrDefault(parts.get(i) + " " + parts.get(i + 1), Integer.MAX_VALUE);
                if (r < rank) {
                    rank = r;
                    best = i;
                }
            }
            if (best < 0) {
                break;
            }
            parts.set(best, parts.get(best) + parts.remove(best + 1));
        }
        return parts;
    }
}
