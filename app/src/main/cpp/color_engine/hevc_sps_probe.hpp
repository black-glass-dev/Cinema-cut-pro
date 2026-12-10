#pragma once
#include <cstdint>
#include <span>
namespace cinema::color {
struct HevcSpsDepthProbe {
  int luma_bit_depth{};
  int chroma_bit_depth{};
  int configuration_profile_idc{};
  bool found{};
  bool malformed{};
  bool conflicting{};
};
// Parses bounded HEVCDecoderConfigurationRecord (hvcC) extradata and SPS RBSP depth fields.
[[nodiscard]] HevcSpsDepthProbe parse_hvcc_sps_depth(std::span<const std::uint8_t> bytes) noexcept;
}
