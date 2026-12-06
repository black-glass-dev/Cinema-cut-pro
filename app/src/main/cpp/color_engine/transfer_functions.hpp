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

}  // namespace cinema::color
