#pragma once
#include "color_types.hpp"
#include <span>
#include <array>
#include <cstdint>

namespace cinema::color {
enum class LogProfile : std::uint8_t { none, apple_log, apple_log2, sony_slog2, sony_slog3, canon_log, canon_log2, canon_log3, panasonic_vlog, fuji_flog, fuji_flog2, dji_dlog, dji_dlog_m, samsung_log };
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
  LogProfile log_profile{LogProfile::none};
  ColorPrimaries log_primaries{ColorPrimaries::custom};
  bool has_log_profile{};
  bool requires_input_lut{};
  DetectionConfidence log_confidence{DetectionConfidence::unknown};
  std::array<char, 64> evidence{};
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
