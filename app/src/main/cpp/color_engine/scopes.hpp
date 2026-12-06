#pragma once
#include "color_types.hpp"
#include <cstdint>
#include <span>
#include <vector>

namespace cinema::color {
struct ScopeConfig {
  std::uint32_t waveform_width{256};
  std::uint32_t waveform_height{128};
  std::uint32_t histogram_bins{256};
  bool use_rec709_luma{true};
};
struct ScopeResult {
  std::uint32_t width{};
  std::uint32_t height{};
  std::vector<std::uint32_t> waveform;
  std::vector<std::uint64_t> histogram;
  std::array<std::uint64_t, 3> channel_clips{};
};
[[nodiscard]] Result<ScopeResult> compute_scopes(std::span<const Vec3> linear_pixels, ScopeConfig config={});
}  // namespace cinema::color
