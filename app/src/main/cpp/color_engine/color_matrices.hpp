#pragma once
#include "color_types.hpp"

namespace cinema::color {

[[nodiscard]] Mat3 rec709_to_xyz_d65() noexcept;
[[nodiscard]] Mat3 rec2020_to_xyz_d65() noexcept;
[[nodiscard]] Mat3 xyz_d65_to_rec709() noexcept;
[[nodiscard]] Mat3 xyz_d65_to_rec2020() noexcept;
[[nodiscard]] Mat3 multiply(Mat3 a, Mat3 b) noexcept;
[[nodiscard]] Result<Mat3> inverse(Mat3 m) noexcept;
[[nodiscard]] Result<Mat3> bradford_adaptation(float source_white_x, float source_white_y,
                                               float destination_white_x, float destination_white_y) noexcept;
[[nodiscard]] Vec3 apply_d65_to_d65_identity(Vec3 linear) noexcept;

}  // namespace cinema::color
