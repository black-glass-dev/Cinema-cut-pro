# CMakeLists.txt
cmake_minimum_required(VERSION 3.22.1)
project("videoeditor")

set(COLOR_ENGINE_CXX_STANDARD "23" CACHE STRING "C++ standard required by the color engine")
if(NOT COLOR_ENGINE_CXX_STANDARD STREQUAL "23")
    message(FATAL_ERROR "The color engine requires C++23; set COLOR_ENGINE_CXX_STANDARD=23")
endif()

# Use 16 KiB-compatible ELF load segment alignment for Android 15+ devices.
option(COLOR_ENGINE_ENABLE_16K_PAGE_ALIGNMENT "Align Android ELF load segments to 16 KiB" ON)
if(ANDROID AND COLOR_ENGINE_ENABLE_16K_PAGE_ALIGNMENT)
    add_link_options("-Wl,-z,max-page-size=16384")
endif()

# Portable FP32 color-engine reference core. JNI/preview/export wiring is tracked separately.
add_library(
        native_color_engine
        STATIC
        color_engine/color_matrices.cpp
        color_engine/grade_processor_cpu.cpp
        color_engine/lut_engine.cpp
        color_engine/media_color_prober.cpp
        color_engine/hevc_sps_probe.cpp
        color_engine/scopes.cpp
        color_engine/sha256.cpp
        color_engine/transfer_functions.cpp)
target_compile_features(native_color_engine PUBLIC cxx_std_23)
target_include_directories(native_color_engine PUBLIC "${CMAKE_CURRENT_SOURCE_DIR}/color_engine")
target_compile_options(native_color_engine PRIVATE -Wall -Wextra -Wpedantic)
set_target_properties(native_color_engine PROPERTIES POSITION_INDEPENDENT_CODE ON)
option(COLOR_ENGINE_BUILD_TESTS "Build the standalone color-engine host tests" OFF)
if(COLOR_ENGINE_BUILD_TESTS AND NOT ANDROID)
    add_executable(color_engine_tests color_engine/color_engine_tests.cpp)
    target_link_libraries(color_engine_tests PRIVATE native_color_engine)
endif()

# The app target consumes the C++23 v2 core; keep host tests/benchmarks in the root CMake project.
set(TL_BUILD_TESTS OFF CACHE BOOL "Build Timeline Core v2 host tests" FORCE)
set(TL_BUILD_BENCHMARKS OFF CACHE BOOL "Build Timeline Core v2 host benchmarks" FORCE)
add_subdirectory(timeline_core_v2)

add_library(
        transform_engine
        SHARED
        native_transform_jni.cpp
        matrix_math.cpp
        transform_engine.cpp
        keyframe_interpolator.cpp
        crop_perspective.cpp
        motion_path.cpp
        blend_mode_processor.cpp
        native_motion_blur.cpp)

find_library(
        log-lib
        log)

find_library(
        mediandk-lib
        mediandk)

find_library(
        android-lib
        android)

if(NOT DEFINED FFMPEG_PREFIX)
    set(FFMPEG_PREFIX "${CMAKE_CURRENT_SOURCE_DIR}/../../../build/ffmpeg-android/prefix")
endif()
set(FFMPEG_INCLUDE_DIR "${FFMPEG_PREFIX}/include")
if(NOT EXISTS "${FFMPEG_INCLUDE_DIR}/libavcodec/avcodec.h")
    message(FATAL_ERROR "FFmpeg headers are missing. Build the pinned LGPL FFmpeg dependencies first: ${FFMPEG_PREFIX}")
endif()

foreach(ffmpeg_component IN ITEMS avutil avcodec avformat swscale swresample)
    set(ffmpeg_library "${FFMPEG_PREFIX}/lib/lib${ffmpeg_component}.so")
    if(NOT EXISTS "${ffmpeg_library}")
        message(FATAL_ERROR "Required FFmpeg shared library is missing: ${ffmpeg_library}")
    endif()
    add_library("ffmpeg_${ffmpeg_component}" SHARED IMPORTED GLOBAL)
    set_target_properties("ffmpeg_${ffmpeg_component}" PROPERTIES
            IMPORTED_LOCATION "${ffmpeg_library}")
endforeach()

add_library(
        ffmpeg_decoder
        SHARED
        ffmpeg_decoder.cpp)
target_compile_features(ffmpeg_decoder PRIVATE cxx_std_17)
target_include_directories(ffmpeg_decoder PRIVATE "${FFMPEG_INCLUDE_DIR}")
target_link_libraries(
        ffmpeg_decoder
        ffmpeg_avformat
        ffmpeg_avcodec
        ffmpeg_swscale
        ffmpeg_swresample
        ffmpeg_avutil
        ${mediandk-lib}
        ${android-lib}
        ${log-lib})

find_library(
        jnigraphics-lib
        jnigraphics)

# MotionCam Pro .mcraw decoder. The decoder itself is upstream C++17; the
# small Android-only JNI wrapper exposes RAW frames and metadata to Kotlin.
set(MOTIONCAM_DECODER_ROOT ${CMAKE_CURRENT_SOURCE_DIR}/third_party/motioncam_decoder)
add_library(
        motioncam_decoder
        STATIC
        ${MOTIONCAM_DECODER_ROOT}/lib/Decoder.cpp
        ${MOTIONCAM_DECODER_ROOT}/lib/RawData.cpp
        ${MOTIONCAM_DECODER_ROOT}/lib/RawData_Legacy.cpp)
target_include_directories(
        motioncam_decoder
        PUBLIC
        ${MOTIONCAM_DECODER_ROOT}/lib/include
        ${MOTIONCAM_DECODER_ROOT}/thirdparty)
target_compile_features(motioncam_decoder PUBLIC cxx_std_17)
# RAW demosaic and decompression run on every preview frame. Keep debug-device builds optimized
# enough to be usable while preserving native symbols for diagnosing issues.
target_compile_options(motioncam_decoder PRIVATE $<$<CONFIG:Debug>:-O2>)
set_target_properties(motioncam_decoder PROPERTIES POSITION_INDEPENDENT_CODE ON)

add_library(
        motioncam_preview
        SHARED
        mcraw_jni.cpp
        mcraw_preview_renderer.cpp)
target_include_directories(motioncam_preview PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})
target_compile_features(motioncam_preview PRIVATE cxx_std_17)
target_compile_options(motioncam_preview PRIVATE $<$<CONFIG:Debug>:-O2>)
target_link_libraries(
        motioncam_preview
        motioncam_decoder
        ${log-lib}
        ${jnigraphics-lib})

target_link_libraries(
        transform_engine
        ${log-lib}
        ${jnigraphics-lib})

add_library(
        export_core
        SHARED
        export_core.cpp
        render_frame.cpp
        transform_eval.cpp
        color_eval.cpp
        lut_processor.cpp
        frame_compositor.cpp
        blend_mode_processor.cpp
        audio_mixer.cpp
        native_export_jni.cpp)

target_link_libraries(
        export_core
        ${log-lib})

add_library(
        native_timeline_core
        SHARED
        timeline_core_v2_jni.cpp
)
target_compile_features(native_timeline_core PRIVATE cxx_std_23)
target_link_libraries(
        native_timeline_core
        timeline_core_v2
        ${log-lib}
)

# Optional native metadata/color JNI bridge. FFmpeg dependencies are Android-only;
# host C++23 tests continue to build native_color_engine without these libraries.
add_library(native_color_engine_jni SHARED
        color_engine/color_engine_jni.cpp
        color_engine/ffmpeg_color_prober.cpp)
target_compile_features(native_color_engine_jni PRIVATE cxx_std_23)
target_compile_options(native_color_engine_jni PRIVATE -Wall -Wextra -Wpedantic -O2)
target_include_directories(native_color_engine_jni PRIVATE "${FFMPEG_INCLUDE_DIR}" "${CMAKE_CURRENT_SOURCE_DIR}/color_engine")
target_link_libraries(native_color_engine_jni PRIVATE native_color_engine ffmpeg_avformat ffmpeg_avcodec ffmpeg_avutil ${log-lib})
