cmake_minimum_required(VERSION 3.22)
project(main10_probe_harness LANGUAGES CXX)
set(CMAKE_CXX_STANDARD 23)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
find_package(PkgConfig REQUIRED)
pkg_check_modules(AVFORMAT REQUIRED IMPORTED_TARGET libavformat)
pkg_check_modules(AVCODEC REQUIRED IMPORTED_TARGET libavcodec)
pkg_check_modules(AVUTIL REQUIRED IMPORTED_TARGET libavutil)
add_executable(main10_probe_harness
  main10_probe_harness.cpp
  ../app/src/main/cpp/color_engine/ffmpeg_color_prober.cpp
  ../app/src/main/cpp/color_engine/media_color_prober.cpp
  ../app/src/main/cpp/color_engine/hevc_sps_probe.cpp)
target_include_directories(main10_probe_harness PRIVATE ../app/src/main/cpp/color_engine)
target_link_libraries(main10_probe_harness PRIVATE PkgConfig::AVFORMAT PkgConfig::AVCODEC PkgConfig::AVUTIL)
target_compile_options(main10_probe_harness PRIVATE -Wall -Wextra -Wpedantic)
