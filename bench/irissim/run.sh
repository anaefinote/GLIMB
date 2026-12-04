#!/bin/bash
# run.sh <shader.frag> <16f|rgba8|r11|x> [uint]
# Compiles glsl/pass.vert + the fragment shader with Mesa's Intel compiler on a fake Iris Xe
# (Alder Lake GT2, PCI 0x46a6 - the Surface Pro 9's GPU) through drm-shim, and prints the native code.
# MESA_BUILD = a Mesa build dir configured with -Dgallium-drivers=iris -Dtools=drm-shim,intel
B=${MESA_BUILD:?set MESA_BUILD to your Mesa build directory}
export LD_PRELOAD=$B/src/intel/tools/libintel_noop_drm_shim.so
export INTEL_STUB_GPU_DEVICE_ID=0x46a6
export LD_LIBRARY_PATH=$B/src/egl:$B/src/gbm:$B/src/mapi/shared-glapi:$B/src/glx
export LIBGL_DRIVERS_PATH=$B/src/gallium/targets/dril
export GBM_BACKENDS_PATH=$B/src/gbm/backends/dri
export __EGL_VENDOR_LIBRARY_FILENAMES=/nonexistent
export MESA_SHADER_CACHE_DISABLE=true
export INTEL_DEBUG=fs
"$(dirname "$0")/compile" glsl/pass.vert "glsl/$1" "$2" "$3" 2>&1
