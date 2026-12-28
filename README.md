# Cut Me a Trailer

Say "a heist film about a sandwich", and two seconds later there is a trailer: fourteen shots from the film, new titles, a new name, music, and a
deep voice that reads it all out. Say "funnier", and it is cut again.

It is all Java, in one process, on one computer. No Python, no cloud:

- **[jitNN](https://github.com/beestream-ai/jitNN)** looks at every still of the film, and finds out how near things are, so that the titles stand *behind* the actors.
- **[jitLLM](https://github.com/beehive-lab/jitLLM)** runs the director, a language model, through [Quarkus LangChain4j](https://docs.quarkiverse.io/quarkus-langchain4j/dev/).
- **[TornadoVM](https://github.com/beehive-lab/TornadoVM)** compiles Java for the GPU: the search for shots, and the map of the film that you see moving.
- **[jinfer](https://github.com/qxoticai/qxotic)** speaks, on the CPU, with a network of 10 MB, while the GPU is busy with the film.
- **[Quarkus](https://quarkus.io)** puts it on a page.

![Somebody asks for a heist film about a sandwich; shots fly out of a map of the film, and the trailer plays, with titles behind the actors](media/cut-me-a-trailer.gif)

[The video, with sound](media/cut-me-a-trailer.mp4), 45 seconds at real speed on an RTX 3070. The GIF shows parts of it.

## Run it

```bash
git clone https://github.com/mikepapadim/cut-me-a-trailer && cd cut-me-a-trailer
jbang trailer
```

Then open http://localhost:8101. The first start downloads 3.6 GB: the networks and two films to `~/.cache/cut-me-a-trailer`, and the
language model to `~/.langchain4j`. TornadoVM comes from Maven Central; there is no SDK to install.

You need Linux x86-64, an NVIDIA GPU with 8 GB (the demo takes 4.2), its driver, and the CUDA toolkit 12.6 or newer. JBang fetches JDK 25 if you do not have it.

**Mac:** the Metal driver and MLX for Apple silicon are included. Tested on a Mac with an M4 Pro, with JBang.
[MAC_TESTING.md](MAC_TESTING.md) lists what is left to test.

`PORT` changes the port, and `GPU_MEMORY` (6GB) how much of the GPU Java may use. The server listens on localhost only.

### Start faster with Leyden

```bash
./run.sh
```

The first run builds the demo and records an [AOT cache](https://openjdk.org/jeps/514). Later runs start from that cache. It needs
JDK 25 on the `PATH` or in `JAVA_HOME`. `./run.sh --plain` starts without the cache.

| Median of 5 starts, RTX 3070, JDK 25.0.1 | Without | With |
|---|---:|---:|
| The page answers | 0.40 s | 0.18 s |
| The film is looked at, and you can search it | 12.0 s | 11.5 s |
| The director is ready | 15.4 s | 15.1 s |

Most of that time is loading the networks and looking at 1,260 stills, and the cache does not help there.

## Try

1. **Choose a kind of film**, or write your own: "a film about taxes" works too.
2. **Press Funnier, Darker or Stranger**, or write what should change.
3. **Click a shot** to give it another title, or to look for something else in its place.
4. **Find something in the film**: "someone screaming", "a full moon".
5. **Take your own video**, at least 25 seconds. It stays on your computer.
6. **Save the trailer as a video.**
7. **Show the code.**

## How it works

```
film ─> stills ─> CLIP (jitNN) ─> 512 numbers each ─┬─> map (TornadoVM)
                                                    ├─> what is in it? ─> director (jitLLM) ─> "a girl, scared, in the dark"
                                                    └─> best still for each line (TornadoVM) ─> shots ─> page ─> titles behind actors (jitNN)
```

1. **Looking.** [CLIP](https://github.com/openai/CLIP) turns stills and sentences into numbers that can be compared. [`Eye`](src/main/java/demo/trailer/Eye.java) runs it from its ONNX file.
2. **The map.** [`Galaxy`](src/main/java/demo/trailer/Galaxy.java) compares all stills with each other, and lets those that are alike
   pull each other closer (t-SNE), in kernels written in Java.
3. **Directing.** The language model never sees the film. It gets the wish and a list of what CLIP found, and writes titles and fourteen
   lines like "a girl looking back, scared". See [`Director`](src/main/java/demo/trailer/Director.java).
4. **Cutting.** [`Cut`](src/main/java/demo/trailer/Cut.java) finds the best still for each line while the model still writes the next one. No black pictures, no credits, no cut inside a shot, nothing twice.
5. **Playing.** The page sends each picture of a shot with a title to the server, [Depth Anything V2](https://github.com/DepthAnything/Depth-Anything-V2)
   says how near everything is, and what is nearer than the title covers it. In the last shot time stops, and the camera moves on through the depth.
6. **Look and music.** CLIP also says which of ten kinds of film a wish is most like. Each kind has its colours, its rhythm of cuts, and its
   music, which [a few rules](src/main/resources/META-INF/resources/music.js) write in the browser. Nothing is a recording.
7. **The narrator.** [`Voice`](src/main/java/demo/trailer/Voice.java) reads the titles with [Inflect](https://github.com/owenawsong/Inflect), a line of 2 seconds in about 0.3 on an i9-14900. The browser makes the voice deeper.

### Which library multiplies?

The map needs 2,048 x 2,048 products of 512 numbers. [`Alike`](src/main/java/demo/trailer/Alike.java) has four ways to do that, and takes the first that
works: a CUDA Tile kernel written in Java, cuBLAS, MLX on a Mac, or a plain Java kernel. The page says which one runs.

| Median of 40 runs, RTX 3070 | Time on the GPU |
|---|---:|
| Plain Java kernel | 7.81 ms |
| cuBLAS, 32 bits | 0.29 ms |
| CUDA Tile kernel in Java, 16 bits | 0.22 ms |

This happens once for each film, so you will not feel the difference; [`AlikeBench`](tools/AlikeBench.java) measures it. CUDA Tile needs
NVIDIA's newest compiler: `scripts/install-tile.sh` puts it under `~/.cut-me-a-trailer`, about 750 MB, and leaves the CUDA of the system alone. The networks
use cuBLAS and cuDNN on NVIDIA. MathDx is not used: nothing here needs a Fourier transform or a solver.

### How good is the director?

[`tools/moods.py`](tools/moods.py) asks for 20 kinds of film and counts. On an RTX 3070, with Sprite Fright:

| | |
|---|---:|
| Trailers with all fourteen shots, five titles and a name | 20 of 20 |
| Different titles, of 120 | 117 |
| First shot after (median) | 0.8 s |
| Whole trailer after (median) | 2.2 s |

Other runs lost a title now and then. If the model stops in the middle, Java asks again.

It is a small model. It likes forests and secrets too much, titles are sometimes odd, and now and then the picture does not show what the title says. That is often the best part.

## Tests

`./mvnw package` runs them, on the GPU. They compare the kernels with plain Java and the networks with ONNX Runtime, and download the networks if they are not there.

## Films and license

The films are [Sprite Fright](https://studio.blender.org/films/sprite-fright/) ([CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)) and
[Sintel](https://durian.blender.org) ([CC BY 3.0](https://creativecommons.org/licenses/by/3.0/)), © Blender Foundation. The recordings in `media/` show Sprite Fright. The trailers are changed versions; the credit is on
their last picture. The networks and their licences are in [NOTICE](NOTICE). The code: [Apache License 2.0](LICENSE).
