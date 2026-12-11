#pragma once
#include "media_color_prober.hpp"
#include <string>
namespace cinema::color {
struct FfmpegProbeResult { int stream_index{-1}; int video_ordinal{-1}; MediaColorMetadata metadata{}; int bit_depth{}; int luma_bit_depth{}; int chroma_bit_depth{}; int raw_sample_depth{}; int descriptor_luma_depth{}; int descriptor_chroma_depth{}; int sps_luma_depth{}; int sps_chroma_depth{}; bool sps_found{}; bool sps_malformed{}; bool sps_conflicting{}; bool depth_conflict{}; std::string resolved_pixel_format{"unknown"}; std::string chroma_subsampling{"unknown"}; int primaries{}; int transfer{}; int matrix{}; int range{}; int max_cll{}; int max_fall{}; bool mastering_display{}; };
[[nodiscard]] Result<FfmpegProbeResult> probe_ffmpeg_path(const char* path, int video_ordinal = 0) noexcept;
[[nodiscard]] Result<FfmpegProbeResult> probe_ffmpeg_fd(int fd, int video_ordinal = 0) noexcept;
}
