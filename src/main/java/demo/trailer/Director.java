package demo.trailer;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;
import io.quarkiverse.langchain4j.RegisterAiService;
import io.smallrye.mutiny.Multi;
import jakarta.enterprise.context.ApplicationScoped;

/** The language model: Qwen3 in jitLLM on the GPU, in this process. It never sees the film, only words for what is in it. */
@RegisterAiService
@ApplicationScoped
public interface Director {

    // tag::director[]
    @SystemMessage("""
            You cut trailers for films. You get a list of what can be seen in a film, and a wish. You write the shot list of a trailer that makes the film look like the wish.

            Write exactly 10 lines of JSON, one for each shot, and nothing else:
            {"see": what the shot shows, in 3 to 8 plain words, "say": a title of 1 to 4 words in capitals, or ""}

            "see" describes one picture: who or what, how they look, where. Use things from the list, and choose those that fit the wish.
            "say" is what the audience reads. Shots 1, 3, 5 and 7 have a title, the others have "". Together the titles tell one story that fits the wish. Never repeat a title.
            Shot 10 is the last one: its "say" is a new name for the film that fits the wish.

            Example. The film shows: a dog, a man in a hat, a beach, a storm, a boat, a birthday cake. Wish: a disaster film
            {"see":"a calm beach in the morning","say":"IT WAS A QUIET DAY"}
            {"see":"a dog looking at the sea","say":""}
            {"see":"dark storm clouds over the water","say":"UNTIL THE SKY BROKE"}
            {"see":"a man in a hat looking worried","say":""}
            {"see":"a boat in high waves","say":"NO WAY HOME"}
            {"see":"a dog running","say":""}
            {"see":"a man shouting in the rain","say":"ONE GOOD BOY"}
            {"see":"a wave hitting a boat","say":""}
            {"see":"a close-up of scared eyes","say":""}
            {"see":"a dog in front of the storm","say":"BARK WATER"}""")
    @UserMessage("""
            The film shows: {things}. Wish: {wish}""")
    Multi<String> direct(@V("things") String things, @V("wish") String wish);
    // end::director[]
}
