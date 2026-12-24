package demo.trailer;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.websockets.next.InboundProcessingMode;
import io.quarkus.websockets.next.OnBinaryMessage;
import io.quarkus.websockets.next.OnClose;
import io.quarkus.websockets.next.OnOpen;
import io.quarkus.websockets.next.OnTextMessage;
import io.quarkus.websockets.next.WebSocket;
import io.quarkus.websockets.next.WebSocketConnection;
import io.smallrye.common.annotation.RunOnVirtualThread;
import io.vertx.core.buffer.Buffer;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

/** Wishes and pictures in; shots, places on the map and depth out. */
@WebSocket(path = "/studio", inboundProcessingMode = InboundProcessingMode.CONCURRENT)
public class StudioSocket {

    private static final Map<String, Studio.Page> PAGES = new ConcurrentHashMap<>();
    private static final ObjectMapper JSON = new ObjectMapper();
    // the first number of a binary message from the page
    private static final int STILLS = 1;
    private static final int PICTURE = 2;

    @Inject
    Studio studio;

    @OnOpen
    void open(WebSocketConnection connection) {
        var page = new Studio.Page() {
            @Override
            public void text(Map<String, ?> message) {
                connection.sendText(message).subscribe().with(done -> { }, failed -> { });
            }

            @Override
            public void bytes(byte[] message) {
                connection.sendBinary(Buffer.buffer(message)).subscribe().with(done -> { }, failed -> { });
            }
        };
        PAGES.put(connection.id(), page);
        studio.watch(page);
    }

    @OnClose
    void close(WebSocketConnection connection) {
        var page = PAGES.remove(connection.id());
        if (page != null) {
            studio.leave(page);
        }
    }

    @OnTextMessage
    @RunOnVirtualThread
    void ask(String text, WebSocketConnection connection) {
        var page = PAGES.get(connection.id());
        if (page == null || text.length() > 4000) {
            return;
        }
        try {
            JsonNode question = JSON.readTree(text);
            String words = question.path("text").asText("").strip();
            words = words.substring(0, Math.min(words.length(), 200));
            switch (question.path("kind").asText()) {
                case "direct" -> studio.direct(words, page);
                case "find" -> page.text(Map.of("kind", "found", "text", words, "stills", studio.find(words)));
                case "film" -> studio.open(Film.of(words));
                case "own" -> studio.own(words, question.path("stills").asInt(), question.path("step").asDouble(Film.STEP));
                case "replace" -> {
                    var used = new ArrayList<Integer>();
                    question.path("used").forEach(still -> used.add(still.asInt()));
                    studio.replace(question.path("number").asInt(), words, question.path("say").asText(""), used, Math.clamp(question.path("seconds").asDouble(2.4), 0.5, 6), page);
                }
                default -> { }
            }
        } catch (Exception e) {
            Logger.getLogger("Trailer").warnf(e, "no answer to %s", text);
            page.text(Map.of("kind", "problem", "text", "That did not work. Try again, or say it in another way."));
        }
    }

    @OnBinaryMessage
    @RunOnVirtualThread
    void picture(Buffer message, WebSocketConnection connection) {
        var page = PAGES.get(connection.id());
        byte[] all = message.getBytes();
        if (page == null || all.length < 8) {
            return;
        }
        var head = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN);
        int kind = head.getInt();
        int number = head.getInt();
        byte[] colours = java.util.Arrays.copyOfRange(all, 8, all.length);
        if (kind == STILLS) {
            studio.own(colours);
        } else if (kind == PICTURE && colours.length == 3 * Eye.WIDE * Eye.HIGH) {
            byte[] near;
            try {
                near = studio.near(colours);
            } catch (RuntimeException e) { // most likely no memory left on the GPU; the trailer goes on without depth
                Logger.getLogger("Trailer").warnf("no depth: %s", e.getMessage());
                near = new byte[0];
            }
            page.bytes(ByteBuffer.allocate(8 + near.length).order(ByteOrder.LITTLE_ENDIAN).putInt(PICTURE).putInt(number).put(near).array());
        }
    }
}
