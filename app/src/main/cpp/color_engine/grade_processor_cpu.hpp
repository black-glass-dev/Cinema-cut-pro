#pragma once
#include "color_types.hpp"
#include <span>
#include <vector>

namespace cinema::color {

// Ordered node semantics: each node consumes the prior node's FP32 output; no intermediate clamp.
[[nodiscard]] Result<Vec3> process_nodes(Vec3 input, std::span<const GradeNodeParams> nodes) noexcept;
[[nodiscard]] Result<std::vector<Vec3>> process_pixels(std::span<const Vec3> pixels,
                                                       std::span<const GradeNodeParams> nodes);
[[nodiscard]] Result<std::vector<Vec3>> bake_3d_lut(std::span<const GradeNodeParams> nodes,
                                                    std::uint32_t size);

}  // namespace cinema::color
