#!/usr/bin/env bash
# Optional: installs the compiler that CUDA Tile kernels need, under ~/.cut-me-a-trailer only, about 750 MB.
# The system's CUDA stays as it is. Without this, the demo uses cuBLAS. Needs Python 3, Linux x86-64 and an NVIDIA GPU.
# By running it you accept NVIDIA's licence: https://docs.nvidia.com/cuda/eula/index.html
set -euo pipefail
home=$HOME/.cut-me-a-trailer
mkdir -p "$home"
python3 -m venv "$home/toolkit"
"$home/toolkit/bin/pip" install -q 'cuda-toolkit[nvcc,nvrtc]==13.5.*' 'nvidia-cuda-tileiras==13.5.*' nvidia-cuda-cccl
nvcc=$(find "$home/toolkit/lib" -path '*/bin/nvcc' -type f | head -1)
printf '#!/bin/sh\nexec "%s" -I"%s" "$@"\n' "$nvcc" "$(dirname "$nvcc")/../include/cccl" > "$home/toolkit/bin/nvcc"
chmod +x "$home/toolkit/bin/nvcc"
"$home/toolkit/bin/nvcc" --version | tail -2
