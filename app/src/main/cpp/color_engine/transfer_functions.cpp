#include "transfer_functions.hpp"

#include <cmath>
#include <limits>

namespace cinema::color {
namespace {
constexpr float kPqM1 = 2610.0F / 16384.0F;
constexpr float kPqM2 = 2523.0F / 32.0F;
constexpr float kPqC1 = 3424.0F / 4096.0F;
constexpr float kPqC2 = 2413.0F / 128.0F;
constexpr float kPqC3 = 2392.0F / 128.0F;
constexpr float kHlgA = 0.17883277F;
constexpr float kHlgB = 1.0F - 4.0F * kHlgA;
constexpr float kHlgC = 0.5F - kHlgA * std::log(4.0F * kHlgA);
constexpr float kDiA = 0.0075F;
constexpr float kDiB = 7.0F;
constexpr float kDiC = 0.07329248F;
constexpr float kDiM = 10.44426855F;
constexpr float kDiLinearCut = 0.00262409F;
constexpr float kDiLogCut = 0.02740668F;
constexpr float kLn10 = 2.30258509299404568402F;

float signed_pow(float x, float p) noexcept {
  return std::copysign(std::pow(std::fabs(x), p), x);
}
}  // namespace

float encode_srgb(float x) noexcept {
  return x <= 0.0031308F ? 12.92F * x : 1.055F * std::pow(x, 1.0F / 2.4F) - 0.055F;
}
float decode_srgb(float x) noexcept {
  return x <= 0.04045F ? x / 12.92F : signed_pow((x + 0.055F) / 1.055F, 2.4F);
}
float encode_bt709(float x) noexcept {
  return x < 0.018F ? 4.5F * x : 1.099F * signed_pow(x, 0.45F) - 0.099F;
}
float decode_bt709(float x) noexcept {
  return x < 0.081F ? x / 4.5F : signed_pow((x + 0.099F) / 1.099F, 1.0F / 0.45F);
}
float encode_pq_nits(float nits) noexcept {
  // SMPTE ST 2084; signed extension preserves open-domain CPU intermediates.
  const float y = std::fabs(nits) / 10000.0F;
  const float p = std::pow(y, kPqM1);
  const float numerator = kPqC1 + kPqC2 * p;
  const float denominator = 1.0F + kPqC3 * p;
  const float encoded = std::pow(numerator / denominator, kPqM2);
  return std::copysign(encoded, nits);
}
float decode_pq_nits(float code) noexcept {
  const float v = std::fabs(code);
  const float p = std::pow(v, 1.0F / kPqM2);
  const float numerator = std::max(p - kPqC1, 0.0F);
  const float denominator = kPqC2 - kPqC3 * p;
  if (denominator <= 0.0F) return std::copysign(10000.0F, code);
  return std::copysign(10000.0F * std::pow(numerator / denominator, 1.0F / kPqM1), code);
}
float encode_hlg(float x) noexcept {
  const float a = std::fabs(x);
  const float y = a <= (1.0F / 12.0F) ? std::sqrt(3.0F * a) : kHlgA * std::log(12.0F * a - kHlgB) + kHlgC;
  return std::copysign(y, x);
}
float decode_hlg(float x) noexcept {
  const float a = std::fabs(x);
  const float y = a <= 0.5F ? (a * a) / 3.0F : (std::exp((a - kHlgC) / kHlgA) + kHlgB) / 12.0F;
  return std::copysign(y, x);
}
float encode_sony_slog3(float x) noexcept {
  if (x < 0.01125F) return (x * 171.2102946929F + 95.0F) / 1023.0F;
  return (420.0F + 261.5F * std::log10((x + 0.01F) / 0.19F)) / 1023.0F;
}
float decode_sony_slog3(float code) noexcept {
  const float cv = code * 1023.0F;
  constexpr float toe_code = 0.01125F * 171.2102946929F + 95.0F;
  if (cv < toe_code) return (cv - 95.0F) / 171.2102946929F;
  return 0.19F * std::pow(10.0F, (cv - 420.0F) / 261.5F) - 0.01F;
}
float encode_panasonic_vlog(float x) noexcept {
  const float e = x < 0.01F ? 5.6F * x + 0.125F : 0.241514F * std::log10(x + 0.00873F) + 0.598206F;
  return e;
}
float decode_panasonic_vlog(float code) noexcept {
  return code < 0.181F ? (code - 0.125F) / 5.6F : std::pow(10.0F, (code - 0.598206F) / 0.241514F) - 0.00873F;
}
float encode_davinci_intermediate(float x) noexcept {
  return x < kDiLinearCut ? x * kDiM : (std::log2(x + kDiA) + kDiB) * kDiC;
}
float decode_davinci_intermediate(float y) noexcept {
  return y < kDiLogCut ? y / kDiM : std::exp2(y / kDiC - kDiB) - kDiA;
}

Result<float> encode(TransferFunction t, float x) noexcept {
  if (!std::isfinite(x)) return {{}, ColorError::non_finite};
  switch (t) {
    case TransferFunction::linear: return {x, ColorError::none};
    case TransferFunction::srgb: return {encode_srgb(x), ColorError::none};
    case TransferFunction::bt709: return {encode_bt709(x), ColorError::none};
    case TransferFunction::bt1886: return {signed_pow(x, 1.0F / 2.4F), ColorError::none};
    case TransferFunction::hlg: return {encode_hlg(x), ColorError::none};
    case TransferFunction::pq_st2084: return {encode_pq_nits(x), ColorError::none};
    case TransferFunction::sony_slog3: return {encode_sony_slog3(x), ColorError::none};
    case TransferFunction::panasonic_vlog: return {encode_panasonic_vlog(x), ColorError::none};
    case TransferFunction::davinci_intermediate: return {encode_davinci_intermediate(x), ColorError::none};
    case TransferFunction::apple_log: case TransferFunction::apple_log2:
    case TransferFunction::canon_log: case TransferFunction::canon_log2: case TransferFunction::canon_log3:
    case TransferFunction::arri_logc3_ei800: case TransferFunction::arri_logc4:
    case TransferFunction::sony_slog2: case TransferFunction::fuji_flog: case TransferFunction::fuji_flog2:
    case TransferFunction::nikon_nlog: case TransferFunction::dji_dlog: case TransferFunction::red_log3g10:
    case TransferFunction::blackmagic_film_gen5: case TransferFunction::acescct:
    case TransferFunction::lut_required: return {{}, ColorError::unsupported_profile};
  }
  return {{}, ColorError::unsupported_profile};
}
Result<float> decode(TransferFunction t, float x) noexcept {
  if (!std::isfinite(x)) return {{}, ColorError::non_finite};
  switch (t) {
    case TransferFunction::linear: return {x, ColorError::none};
    case TransferFunction::srgb: return {decode_srgb(x), ColorError::none};
    case TransferFunction::bt709: return {decode_bt709(x), ColorError::none};
    case TransferFunction::bt1886: return {signed_pow(x, 2.4F), ColorError::none};
    case TransferFunction::hlg: return {decode_hlg(x), ColorError::none};
    case TransferFunction::pq_st2084: return {decode_pq_nits(x), ColorError::none};
    case TransferFunction::sony_slog3: return {decode_sony_slog3(x), ColorError::none};
    case TransferFunction::panasonic_vlog: return {decode_panasonic_vlog(x), ColorError::none};
    case TransferFunction::davinci_intermediate: return {decode_davinci_intermediate(x), ColorError::none};
    case TransferFunction::apple_log: case TransferFunction::apple_log2:
    case TransferFunction::canon_log: case TransferFunction::canon_log2: case TransferFunction::canon_log3:
    case TransferFunction::arri_logc3_ei800: case TransferFunction::arri_logc4:
    case TransferFunction::sony_slog2: case TransferFunction::fuji_flog: case TransferFunction::fuji_flog2:
    case TransferFunction::nikon_nlog: case TransferFunction::dji_dlog: case TransferFunction::red_log3g10:
    case TransferFunction::blackmagic_film_gen5: case TransferFunction::acescct:
    case TransferFunction::lut_required: return {{}, ColorError::unsupported_profile};
  }
  return {{}, ColorError::unsupported_profile};
}
}  // namespace cinema::color
