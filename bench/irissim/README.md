# Iris Xe simulator

Predicts how a bloom variant will run on the Iris Xe (Surface Pro 9, Alder Lake GT2, 96 EUs)
without the laptop: the shaders are compiled by **Mesa's Intel compiler** for that exact GPU on a fake
device (drm-shim), the real machine code is counted per basic block, and a three-limit model
(ALU, memory bytes, texture sampler) is calibrated against the measured RGBA16F bloom4k (36.2 ms/chain).

    # once: Ubuntu 24.04, Mesa source (apt-get source mesa), LLVM/clang 20
    meson setup build -Dgallium-drivers=iris -Dvulkan-drivers= -Dtools=drm-shim,intel -Dllvm=enabled \
        -Dplatforms=x11 -Dglx=dri -Degl=enabled -Dgbm=enabled -Dbuildtype=release
    ninja -C build
    gcc -O1 -o compile compile.c -lEGL -lGL
    # per shader (GLSL 3.30 as GLIMB sends it, in glsl/)
    MESA_BUILD=/path/to/mesa/build ./run.sh bloom_blur_karli.frag x uint > out.txt
    python3 blocks.py out.txt        # ALU / math / sampler / control per basic block
    python3 model.py                 # the bloom-chain prediction

Limits of the model: Windows uses Intel's own compiler (IGC), not Mesa's, so the code will differ
somewhat; the cycle costs (2 per SIMD16 ALU instruction, 8 per exp2/log2, 1.25 GHz) are estimates;
it assumes memory, sampler and ALU overlap perfectly. It ranks variants; the laptop gives the numbers.

## Prediction made on 2026-12-04, before the Iris Xe run

| variant | demo | ALU ms | memory ms | sampler ms | predicted chains/s | vs RGBA16F |
|---|---|---|---|---|---|---|
| RGBA16F (measured 27.6) | bloom4k | 23.4 | 36.2 | 36.2 | 27.6 | 1.00x |
| RGBA16F, tight loop | bloom4k_tight | 8.2 | 36.2 | 36.2 | 27.6 | 1.00x |
| RxGxBxA float maths | bloom4k_karl | 44.6 | 19.4 | 18.3 | 22.4 | 0.81x |
| RxGxBxA integer, tight loop | bloom4k_karlint | 22.3 | 19.4 | 18.3 | 44.8 | 1.62x |

Sensitivity (ALU +/-30%, math at 16 cycles, imperfect overlap): bloom4k_karlint 34-52 chains/s,
bloom4k_karl 18-31. The tight loop alone should not help RGBA16F: it is limited by memory, not maths.
