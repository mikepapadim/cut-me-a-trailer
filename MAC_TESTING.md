# Left to test on a Mac

The demo was built and tested on Linux with CUDA. The Metal driver (`tornado-drivers-metal`) and `tornado-mlx` are on the class path, and
the demo should pick them by itself, but **none of this has run on a Mac**.

You need Apple silicon with 16 GB of memory, JDK 25 (arm64), and 5 GB of free disk space.

```bash
git clone https://github.com/mikepapadim/cut-me-a-trailer && cd cut-me-a-trailer
uname -m                                   # arm64
java -XshowSettings:properties -version 2>&1 | grep -E 'os.arch|java.specification.version'   # aarch64 and 25
unset TORNADOVM_HOME
```

## Checklist

- [ ] **1. The tests pass.** `./mvnw package`: 16 tests, 0 failures, and a line `products by MLX`. If `theFastestWayIsRight` says
      "neither cuBLAS nor MLX works here", MLX is the problem; the demo still runs, with the plain kernel.
- [ ] **2. Metal is picked.** `./run.sh --plain` prints `the GPU has looked at a film after ... ms: Apple M..., products by MLX`, and later
      `the director is ready`. If it says CPU, or reports an error, stop here and report it.
- [ ] **3. It works.** Open http://localhost:8101. The stills move into groups. Choose "horror film": fourteen shots fly to the line, with titles.
- [ ] **4. Titles stand behind actors.** Play the trailer. Actors cover parts of the titles, and the edge follows them.
- [ ] **5. Sound, the narrator and saving**, in Safari and in Chrome. Save as video: the file plays, with sound. Safari may not play the films (WebM); note what it says.
- [ ] **6. Your own video.** Take one from the phone, at least 25 seconds.
- [ ] **7. JBang works.** `jbang trailer`, then step 3 again.
- [ ] **8. Leyden works.** `./run.sh --rebuild` prints `Recording the AOT cache, once`, then starts. Stop it and run `./run.sh`: it starts without
      recording. There must be no `[error][aot]` line.
- [ ] **9. Times.** Fill in the table from the log and the page.

| | `./run.sh --plain` | `./run.sh` |
|---|---|---|
| Quarkus started in | | |
| Looked at a film after | | |
| Director ready after | | |
| Time for a still (ms) | | |
| First shot, whole trailer (s) | | |
| Depth of each picture (ms) | | |

## If something fails

- `JAVA_OPTS="-Djitnn.native=false" ./run.sh --plain` runs the networks without MLX. If that works, MLX is the problem.
- Too little memory: `GPU_MEMORY=5GB ./run.sh --plain`.

Then open an issue with the chip and macOS version (`sysctl -n machdep.cpu.brand_string; sw_vers`), `java -version`, the whole output, and a
screenshot. When all of it passes, change the Mac note in the README and delete this file.
