package demo.trailer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import io.quarkus.runtime.Quarkus;
import io.quarkus.runtime.StartupEvent;
import io.vertx.ext.web.Router;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/** Facts for the page, for run.sh and for tests, and the films themselves. */
@Path("/api")
public class StudioApi {

    public record Server(String version, int java, long startMillis, boolean aotCache) {
    }

    public record Reel(String id, String title, int stills, double step, boolean there, double progress, String credit) {
    }

    private static final Map<Film, Double> PROGRESS = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile long startMillis;

    @Inject
    Studio studio;

    @Inject
    Voice voice;

    @ConfigProperty(name = "quarkus.http.port")
    int port;

    void started(@Observes StartupEvent event) {
        startMillis = Start.millis();
        Logger.getLogger("Quarkus").infof("Quarkus started in %d ms, open http://localhost:%d", startMillis, port);
        Thread.ofVirtual().start(() -> {
            for (Film film : Film.values()) { // one after the other, the first film first
                try {
                    film.file.get(done -> PROGRESS.put(film, done));
                } catch (IOException e) {
                    Logger.getLogger("Trailer").warnf("%s: %s", film.title, e.getMessage());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        });
    }

    /** The films, in parts: a player asks for the part that it wants to show. */
    void films(@Observes Router router) {
        for (Film film : Film.values()) {
            router.get("/films/" + film.id).handler(request -> {
                if (!film.file.there()) {
                    request.response().setStatusCode(404).end();
                    return;
                }
                long size = film.file.path().toFile().length();
                long from = 0;
                long to = size - 1;
                String range = request.request().getHeader("Range");
                var asked = range == null ? null : java.util.regex.Pattern.compile("bytes=(\\d+)-(\\d*)").matcher(range);
                var response = request.response().putHeader("Content-Type", "video/webm").putHeader("Accept-Ranges", "bytes");
                if (asked != null && asked.matches()) {
                    from = Long.parseLong(asked.group(1));
                    to = asked.group(2).isEmpty() ? to : Math.min(to, Long.parseLong(asked.group(2)));
                    if (from > to) {
                        response.setStatusCode(416).putHeader("Content-Range", "bytes */" + size).end();
                        return;
                    }
                    response.setStatusCode(206).putHeader("Content-Range", "bytes " + from + "-" + to + "/" + size);
                }
                response.sendFile(film.file.path().toString(), from, to - from + 1);
            });
        }
    }

    @GET
    @Path("/server")
    public Server server() {
        return new Server(Quarkus.class.getPackage().getImplementationVersion(), Runtime.version().feature(), startMillis, Start.AOT_CACHE);
    }

    @GET
    @Path("/status")
    public Studio.Status status() {
        return studio.status();
    }

    @GET
    @Path("/films")
    public List<Reel> reels() {
        return Arrays.stream(Film.values()).map(f -> new Reel(f.id, f.title, f.stills, Film.STEP, f.file.there(), f.file.there() ? 1 : PROGRESS.getOrDefault(f, 0.0), f.credit)).toList();
    }

    /** A whole trailer at once, for tests: {@code /api/direct?wish=a+horror+film}. */
    @GET
    @Path("/direct")
    public List<Map<String, ?>> direct(@QueryParam("wish") String wish) {
        var all = java.util.Collections.synchronizedList(new ArrayList<Map<String, ?>>());
        studio.direct(wish, new Studio.Page() {
            @Override
            public void text(Map<String, ?> message) {
                all.add(message);
            }

            @Override
            public void bytes(byte[] message) {
            }
        });
        return all;
    }

    /** A title, as the narrator says it. */
    @GET
    @Path("/voice")
    @Produces("audio/wav")
    public java.util.concurrent.CompletionStage<byte[]> voice(@QueryParam("say") @jakarta.ws.rs.DefaultValue("") String say) {
        return voice.say(say.substring(0, Math.min(60, say.length())));
    }

    /** Parts of the source, for "Show the code". */
    @GET
    @Path("/code")
    public Map<String, String> code() {
        var parts = new java.util.LinkedHashMap<String, String>();
        parts.put("jitNN: what is in a still", part("Eye", "eye"));
        parts.put("jitLLM: the director", part("Director", "director"));
        parts.put("jinfer: the narrator", part("Voice", "voice"));
        parts.put("TornadoVM: the map", part("Galaxy", "kernels"));
        parts.put("CUDA Tile in Java", part("Alike", "tile"));
        parts.put("Choosing a shot", part("Cut", "cut"));
        return parts;
    }

    private static String part(String file, String tag) {
        try (var in = StudioApi.class.getResourceAsStream("/code/" + file + ".java")) {
            String all = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            return all.substring(all.indexOf('\n', all.indexOf("// tag::" + tag + "[")) + 1, all.indexOf("// end::" + tag + "[")).stripTrailing().stripIndent();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
