#include "grade_processor_cpu.hpp"
#include <cmath>

namespace cinema::color {
Result<Vec3> process_nodes(Vec3 x, std::span<const GradeNodeParams> nodes) noexcept {
  for (const auto& node : nodes) {
    if (!std::isfinite(node.exposure_stops) || !std::isfinite(node.saturation) ||
        !std::isfinite(node.opacity) || !std::isfinite(x.r+x.g+x.b)) return {{}, ColorError::non_finite};
    const float a = node.opacity;
    const float gain = std::exp2(node.exposure_stops);
    Vec3 graded{(x.r * gain) + node.offset.r, (x.g * gain) + node.offset.g, (x.b * gain) + node.offset.b};
    const float y = 0.2126F * graded.r + 0.7152F * graded.g + 0.0722F * graded.b;
    graded = {y + (graded.r-y)*node.saturation, y + (graded.g-y)*node.saturation, y + (graded.b-y)*node.saturation};
    x = mix(x, graded, a);
  }
  if (!std::isfinite(x.r+x.g+x.b)) return {{}, ColorError::non_finite};
  return {x, ColorError::none};
}
Result<std::vector<Vec3>> process_pixels(std::span<const Vec3> pixels, std::span<const GradeNodeParams> nodes) {
  std::vector<Vec3> out;
  out.reserve(pixels.size());
  for (const auto p : pixels) {
    const auto result = process_nodes(p, nodes);
    if (!result) return {{}, result.error};
    out.push_back(result.value);
  }
  return {std::move(out), ColorError::none};
}
Result<std::vector<Vec3>> bake_3d_lut(std::span<const GradeNodeParams> nodes, std::uint32_t size) {
  if (size < 2 || size > 65) return {{}, ColorError::invalid_argument};
  const auto count = static_cast<std::size_t>(size) * size * size;
  std::vector<Vec3> result;
  result.reserve(count);
  const float denominator = static_cast<float>(size - 1);
  for (std::uint32_t b=0;b<size;++b) for (std::uint32_t g=0;g<size;++g) for (std::uint32_t r=0;r<size;++r) {
    const Vec3 input{static_cast<float>(r)/denominator, static_cast<float>(g)/denominator, static_cast<float>(b)/denominator};
    const auto graded = process_nodes(input, nodes);
    if (!graded) return {{}, graded.error};
    result.push_back(graded.value);
  }
  return {std::move(result), ColorError::none};
}
}  // namespace cinema::color
