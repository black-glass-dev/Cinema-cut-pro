# Headless production GLSL check

`.github/workflows/host-production-glsl.yml` installs Mesa EGL/GLES development packages and runs the production GLSL pixel harness under software rendering (`EGL_PLATFORM=surfaceless`, `LIBGL_ALWAYS_SOFTWARE=1`). The Python driver extracts the raw `VERTEX_SHADER` and `FRAGMENT_SHADER` literals from `AdjustmentShaderSource.kt`; the C++ test compiles and links those exact extracted strings in an EGL OpenGL ES 3 context. It binds the actual production vertex attributes to a fullscreen triangle and constant center UV. It does not maintain a copied shader implementation.

The pixel harness uses normalized full-range floating-point signal values, RGBA32F input/output textures and framebuffer, a 1x1 viewport, and a 2x2x2 constant 3D LUT. Its 8-bit S-Log3 samples are code values divided by 255, matching the normalized sample domain of this test; they are not claimed to reproduce Android decoder YUV range or chroma processing. Alpha is carried through. Identity/matrix tests have 0.0005 absolute RGB tolerance; transform+grade, LUT, and tone-map vectors have 0.001; the 8-bit S-Log3 vector allows 0.006 for floating-point implementation differences. All harness failures exit nonzero. CI context/compile/link/assertion failures fail the job; there is no skip-to-success path. The CI log is retained as an artifact.

Coverage includes neutral identity, enabled identity input/output matrices, a channel-swap row-matrix direction check, exact shader S-Log3 decode plus BT.709 OETF against independent scalar formula calculations at 8-bit grayscale samples 24, 43, 105, 180, and 235, creative-only saturation removal, transform plus saturation removal, constant LUT, simple tone map, and required-uniform absence rejection. Matrix vectors use synthetic matrices and do **not** establish S-Gamut3.Cine matrix direction, chromatic adaptation, or a Sony/ASWF reference transform. The test does not establish production Android signal range, real gamut conversion, decoder values, 10-bit precision, export codec behavior, or F23 behavior. Host llvmpipe results must be reported separately from Android instrumentation.

Run locally on a Linux host with Mesa EGL/GLES development files and a C++17 compiler:

```sh
EGL_PLATFORM=surfaceless LIBGL_ALWAYS_SOFTWARE=1 python3 tools/host_glsl/extract_and_run.py
```

Normal Log export remains fail-closed until the selected curve, gamut, matrix direction, working/output transform, and Android signal-range behavior have complete authoritative pixel validation. In particular, this harness does not equate MCpro `mslog3` with Sony S-Log3.
