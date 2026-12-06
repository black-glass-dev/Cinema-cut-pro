#pragma once
#include "color_types.hpp"
#include <span>

namespace cinema::color {
struct MediaColorMetadata {
  std::uint16_t primaries{};
  std::uint16_t transfer{};
  std::uint16_t matrix{};
  bool full_range{};
  bool has_nclx{};
  std::uint8_t bit_depth{};
  std::uint8_t codec_profile_idc{};
  std::uint8_t chroma_format_idc{};
  bool has_mastering_display_metadata{};
  bool has_content_light_metadata{};
  bool has_dolby_vision_configuration{};
  std::uint32_t width{};
  std::uint32_t height{};
};
struct TransferDetection {
  TransferFunction transfer{TransferFunction::lut_required};
  DetectionConfidence confidence{DetectionConfidence::unknown};
};
struct PrimariesDetection {
  ColorPrimaries primaries{ColorPrimaries::custom};
  DetectionConfidence confidence{DetectionConfidence::unknown};
};
[[nodiscard]] TransferDetection resolve_cicp_transfer(std::uint16_t code) noexcept;
[[nodiscard]] PrimariesDetection resolve_cicp_primaries(std::uint16_t code) noexcept;
// Bounded ISO BMFF metadata subset used for color signalling; never follows offsets outside input.
[[nodiscard]] Result<MediaColorMetadata> probe_iso_bmff_color(std::span<const std::uint8_t> bytes) noexcept;
}  // namespace cinema::color
