#pragma once
#include "color_types.hpp"
#include <string>
#include <string_view>
#include <vector>

namespace cinema::color {

struct CubeLut {
  std::string title;
  std::string content_hash;
  Vec3 domain_min{0.0F, 0.0F, 0.0F};
  Vec3 domain_max{1.0F, 1.0F, 1.0F};
  std::vector<Vec3> one_d;
  std::vector<Vec3> three_d;  // red varies fastest, then green, then blue
  std::uint32_t size_3d{};

  [[nodiscard]] static Result<CubeLut> parse(std::string_view text);
  [[nodiscard]] Result<Vec3> apply(Vec3 input) const noexcept;
};

[[nodiscard]] Vec3 tetrahedral_sample(const std::vector<Vec3>& cube, std::uint32_t size, Vec3 coordinate) noexcept;

}  // namespace cinema::color
