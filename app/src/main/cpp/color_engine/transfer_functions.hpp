#pragma once

#include "color_types.hpp"

namespace cinema::color {

// PQ operates on absolute luminance in nits (0..10000); other transfer functions operate
// on normalized linear-light/code values. Negative values use documented signed extensions
// for scene-referred intermediates; those extensions are not part of the delivery standards.
[[nodiscard]] Result<float> encode(TransferFunction transfer, float linear_or_nits) noexcept;
[[nodiscard]] Result<float> decode(TransferFunction transfer, float code_value) noexcept;

[[nodiscard]] float encode_srgb(float linear) noexcept;
[[nodiscard]] float decode_srgb(float code) noexcept;
[[nodiscard]] float encode_bt709(float linear) noexcept;
[[nodiscard]] float decode_bt709(float code) noexcept;
[[nodiscard]] float encode_pq_nits(float nits) noexcept;
[[nodiscard]] float decode_pq_nits(float code) noexcept;
[[nodiscard]] float encode_hlg(float scene_linear) noexcept;
[[nodiscard]] float decode_hlg(float code) noexcept;
[[nodiscard]] float encode_sony_slog3(float scene_linear) noexcept;
[[nodiscard]] float decode_sony_slog3(float code) noexcept;
[[nodiscard]] float encode_panasonic_vlog(float scene_linear) noexcept;
[[nodiscard]] float decode_panasonic_vlog(float code) noexcept;
[[nodiscard]] float encode_davinci_intermediate(float scene_linear) noexcept;
[[nodiscard]] float decode_davinci_intermediate(float code) noexcept;
[[nodiscard]] float encode_apple_log(float linear) noexcept;
[[nodiscard]] float decode_apple_log(float code) noexcept;
[[nodiscard]] float encode_sony_slog2(float linear) noexcept;
[[nodiscard]] float decode_sony_slog2(float code) noexcept;
[[nodiscard]] float encode_canon_log(float linear) noexcept;
[[nodiscard]] float decode_canon_log(float code) noexcept;
[[nodiscard]] float encode_canon_log2(float linear) noexcept;
[[nodiscard]] float decode_canon_log2(float code) noexcept;
[[nodiscard]] float encode_canon_log3(float linear) noexcept;
[[nodiscard]] float decode_canon_log3(float code) noexcept;
[[nodiscard]] float encode_arri_logc3_ei800(float linear) noexcept;
[[nodiscard]] float decode_arri_logc3_ei800(float code) noexcept;
[[nodiscard]] float encode_arri_logc4(float linear) noexcept;
[[nodiscard]] float decode_arri_logc4(float code) noexcept;
[[nodiscard]] float encode_fuji_flog(float linear) noexcept;
[[nodiscard]] float decode_fuji_flog(float code) noexcept;
[[nodiscard]] float encode_fuji_flog2(float linear) noexcept;
[[nodiscard]] float decode_fuji_flog2(float code) noexcept;
[[nodiscard]] float encode_nikon_nlog(float linear) noexcept;
[[nodiscard]] float decode_nikon_nlog(float code) noexcept;
[[nodiscard]] float encode_dji_dlog(float linear) noexcept;
[[nodiscard]] float decode_dji_dlog(float code) noexcept;
[[nodiscard]] float encode_red_log3g10(float linear) noexcept;
[[nodiscard]] float decode_red_log3g10(float code) noexcept;
[[nodiscard]] float encode_blackmagic_film_gen5(float linear) noexcept;
[[nodiscard]] float decode_blackmagic_film_gen5(float code) noexcept;
[[nodiscard]] float encode_acescct(float linear) noexcept;
[[nodiscard]] float decode_acescct(float code) noexcept;

}  // namespace cinema::color
