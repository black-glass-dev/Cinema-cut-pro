#pragma once
#include "media_color_prober.hpp"
#include <string>
namespace cinema::color {
struct FfmpegProbeResult { MediaColorMetadata metadata{}; int bit_depth{}; int luma_bit_depth{}; int chroma_bit_depth{}; std::string chroma_subsampling{"unknown"}; int primaries{}; int transfer{}; int matrix{}; int range{}; int max_cll{}; int max_fall{}; bool mastering_display{}; };
[[nodiscard]] Result<FfmpegProbeResult> probe_ffmpeg_path(const char* path) noexcept;
[[nodiscard]] Result<FfmpegProbeResult> probe_ffmpeg_fd(int fd) noexcept;
}
