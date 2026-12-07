#pragma once

#include <array>
#include <cstddef>
#include <cstdint>
#include <string_view>

namespace cinema::color {

enum class TransferFunction : std::uint32_t {
  linear, srgb, bt709, bt1886, hlg, pq_st2084, sony_slog3, panasonic_vlog,
  davinci_intermediate, apple_log, apple_log2, canon_log, canon_log2, canon_log3,
  arri_logc3_ei800, arri_logc4, sony_slog2, fuji_flog, fuji_flog2, nikon_nlog,
  dji_dlog, red_log3g10, blackmagic_film_gen5, acescct, lut_required
};
enum class ColorPrimaries : std::uint32_t {
  rec709, rec2020, display_p3, aces_ap0, aces_ap1, custom, apple_wide_gamut,
  canon_cinema_gamut, arri_wide_gamut3, arri_wide_gamut4, sony_s_gamut3,
  sony_s_gamut3_cine, fuji_gamut, fuji_gamut_c, dji_gamut, red_wide_gamut_rgb,
  blackmagic_wide_gamut, davinci_wide_gamut
};
enum class PrecisionTier : std::uint32_t { fp32, fp16, sdr8_fallback };
enum class DetectionConfidence : std::uint32_t { unknown, inferred_fallback, codec_cicp, exact_container_tag };

enum class ColorError : std::uint32_t { none, invalid_argument, malformed_input, unsupported_profile, size_limit, non_finite };

template <typename T> struct Result {
  T value{};
  ColorError error{ColorError::none};
  [[nodiscard]] constexpr explicit operator bool() const noexcept { return error == ColorError::none; }
};

struct Vec3 {
  float r{};
  float g{};
  float b{};
};

struct Mat3 {
  std::array<float, 9> v{};
  [[nodiscard]] constexpr Vec3 apply(Vec3 x) const noexcept {
    return {v[0] * x.r + v[1] * x.g + v[2] * x.b,
            v[3] * x.r + v[4] * x.g + v[5] * x.b,
            v[6] * x.r + v[7] * x.g + v[8] * x.b};
  }
};

// CPU/shader interchange layout. Each member is a vec4-sized std140 slot. Keep offsets
// explicit so host tests can detect accidental ABI drift before the Android JNI is enabled.
struct alignas(16) GradeUniformBlock {
  std::array<float, 4> exposure_saturation{};
  std::array<float, 4> offset_opacity{};
  std::array<std::uint32_t, 4> modes{};
};
static_assert(alignof(GradeUniformBlock) == 16);
static_assert(offsetof(GradeUniformBlock, exposure_saturation) == 0);
static_assert(offsetof(GradeUniformBlock, offset_opacity) == 16);
static_assert(offsetof(GradeUniformBlock, modes) == 32);
static_assert(sizeof(GradeUniformBlock) == 48);

struct GradeNodeParams {
  float exposure_stops{};
  float saturation{1.0F};
  Vec3 offset{};
  float opacity{1.0F};
};

struct RawFrameDescriptor {
  std::uint32_t width{};
  std::uint32_t height{};
  std::uint32_t pixel_format{};
  std::uint32_t row_stride_bytes{};
  float black_level{};
  float white_level{1.0F};
  std::array<float, 4> white_balance{1.0F, 1.0F, 1.0F, 1.0F};
};

[[nodiscard]] constexpr float mix(float a, float b, float t) noexcept { return a + (b - a) * t; }
[[nodiscard]] constexpr Vec3 mix(Vec3 a, Vec3 b, float t) noexcept {
  return {mix(a.r, b.r, t), mix(a.g, b.g, t), mix(a.b, b.b, t)};
}
[[nodiscard]] constexpr Vec3 operator+(Vec3 a, Vec3 b) noexcept { return {a.r+b.r,a.g+b.g,a.b+b.b}; }
[[nodiscard]] constexpr Vec3 operator-(Vec3 a, Vec3 b) noexcept { return {a.r-b.r,a.g-b.g,a.b-b.b}; }
[[nodiscard]] constexpr Vec3 operator*(Vec3 a, float s) noexcept { return {a.r*s,a.g*s,a.b*s}; }

}  // namespace cinema::color
