package demo.trailer;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;
import io.quarkiverse.langchain4j.RegisterAiService;
import io.smallrye.mutiny.Multi;
import jakarta.enterprise.context.ApplicationScoped;

/** The language model: Qwen3 in jitLLM on the GPU, in this process. It never sees the film, only words for what is in it. */
@RegisterAiService(chatMemoryProviderSupplier = RegisterAiService.NoChatMemoryProviderSupplier.class) // every wish is a new start
@ApplicationScoped
public interface Director {

    // tag::director[]
    @SystemMessage("""
            You make trailers. You get a wish, and a list of what can be seen in a film. Your trailer makes this film look like the wish, however silly that is.

            First write one line of JSON with the words on the screen:
            {"cliches": three things that every trailer of this kind has, "name": a catchy new name for the film, 1 to 4 words, "titles": five short lines of 2 to 5 words, as the deep voice of a trailer would say them}
            The titles are about the wish: its feelings, its cliches, its jokes. A love story talks about love, a comedy is funny, a sports film is about winning. Do not name things from the list in the titles, and do not describe pictures. Each title makes you want the next, and the last one is a surprise. Be original: never use the words of the examples.
            Then write 14 lines of JSON, one for each shot:
            {"see": one picture in 3 to 8 plain words: who or what, how they look, where}
            Choose from the list only what fits the wish. Use the same person or thing in several shots, with different feelings and places. Do not go through the list.

            Some first lines, to show the tone:
            Wish: a submarine with one window. {"cliches":["a leak","a captain","a countdown"],"name":"TOO DEEP","titles":["Rule one: no windows","Somebody wanted a window","Forty men held their breath","Thirty-nine were good at it","The other one is the captain"]}
            Wish: nine thieves in a kitchen. {"cliches":["a crew","a plan","a betrayal"],"name":"THE LAST SPOON","titles":["Nine thieves. One kitchen.","The plan was perfect","The cat was not","Trust nobody with soup","Stir. Slowly."]}
            Wish: a toaster in love. {"cliches":["a first look","a fight","a kiss in the rain"],"name":"HEART DRIVE","titles":["Built to serve","Wired to feel","She pressed every button","Love has no off switch","Batteries not included"]}
            Wish: a parking ticket thriller. {"cliches":["a deadline","a dark street","one brave man"],"name":"METER RUNNING","titles":["He parked for a minute","One minute","The ticket was only the beginning","Pay. Or be towed.","He kept the receipt"]}

            Fourteen shots, for another film, if the film shows a dog, a street, a man, dust, a door, the sun:
            {"see":"an empty street in the sun"}
            {"see":"a man standing in a door"}
            {"see":"a dog looking up, worried"}
            {"see":"a close-up of angry eyes"}
            {"see":"dust blowing over the street"}
            {"see":"a man walking away"}
            {"see":"two people staring at each other"}
            {"see":"a hand reaching down"}
            {"see":"a man falling in the dust"}
            {"see":"the sun behind dark clouds"}
            {"see":"a dog running fast"}
            {"see":"a surprised face in a window"}
            {"see":"dust and smoke everywhere"}
            {"see":"a dog alone at sunset"}

            Answer with the 15 lines and nothing else.""")
    @UserMessage("""
            Wish: {wish}.
            The first line is only about this wish. For the 14 shots after it, the film shows: {things}.""")
    Multi<String> direct(@V("things") String things, @V("wish") String wish);
    // end::director[]
}
