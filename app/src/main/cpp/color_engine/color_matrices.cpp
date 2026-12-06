#include "color_matrices.hpp"
#include <cmath>

namespace cinema::color {
namespace {
constexpr Mat3 kBradford{{0.8951F, 0.2664F, -0.1614F, -0.7502F, 1.7135F, 0.0367F, 0.0389F, -0.0685F, 1.0296F}};
constexpr Mat3 kBradfordInv{{0.9869929F, -0.1470543F, 0.1599627F, 0.4323053F, 0.5183603F, 0.0492912F, -0.0085287F, 0.0400428F, 0.9684867F}};
Vec3 white_xyz(float x, float y) noexcept {
  if (!(y > 0.0F)) return {};
  return {x / y, 1.0F, (1.0F - x - y) / y};
}
}  // namespace

Mat3 rec709_to_xyz_d65() noexcept { return {{0.4123908F, 0.3575843F, 0.1804808F, 0.2126390F, 0.7151687F, 0.0721923F, 0.0193308F, 0.1191948F, 0.9505322F}}; }
Mat3 rec2020_to_xyz_d65() noexcept { return {{0.6369580F, 0.1446169F, 0.1688810F, 0.2627002F, 0.6779981F, 0.0593017F, 0.0000000F, 0.0280727F, 1.0609851F}}; }
Result<Mat3> inverse(Mat3 m) noexcept {
  const auto& a = m.v;
  const float d = a[0] * (a[4] * a[8] - a[5] * a[7]) - a[1] * (a[3] * a[8] - a[5] * a[6]) + a[2] * (a[3] * a[7] - a[4] * a[6]);
  if (!std::isfinite(d) || std::fabs(d) < 1.0e-12F) return {{}, ColorError::invalid_argument};
  const float k = 1.0F / d;
  return {{{(a[4]*a[8]-a[5]*a[7])*k, (a[2]*a[7]-a[1]*a[8])*k, (a[1]*a[5]-a[2]*a[4])*k,
             (a[5]*a[6]-a[3]*a[8])*k, (a[0]*a[8]-a[2]*a[6])*k, (a[2]*a[3]-a[0]*a[5])*k,
             (a[3]*a[7]-a[4]*a[6])*k, (a[1]*a[6]-a[0]*a[7])*k, (a[0]*a[4]-a[1]*a[3])*k}}, ColorError::none};
}
Mat3 xyz_d65_to_rec709() noexcept { return inverse(rec709_to_xyz_d65()).value; }
Mat3 xyz_d65_to_rec2020() noexcept { return inverse(rec2020_to_xyz_d65()).value; }
Mat3 multiply(Mat3 a, Mat3 b) noexcept {
  Mat3 o{};
  for (int r=0;r<3;++r) for (int c=0;c<3;++c) for (int k=0;k<3;++k) o.v[r*3+c] += a.v[r*3+k] * b.v[k*3+c];
  return o;
}
Result<Mat3> bradford_adaptation(float sx, float sy, float dx, float dy) noexcept {
  if (!(sx > 0 && sy > 0 && dx > 0 && dy > 0) || !std::isfinite(sx+sy+dx+dy)) return {{}, ColorError::invalid_argument};
  const Vec3 s = kBradford.apply(white_xyz(sx, sy));
  const Vec3 d = kBradford.apply(white_xyz(dx, dy));
  if (std::fabs(s.r) < 1e-8F || std::fabs(s.g) < 1e-8F || std::fabs(s.b) < 1e-8F) return {{}, ColorError::invalid_argument};
  const Mat3 diagonal{{d.r/s.r,0,0, 0,d.g/s.g,0, 0,0,d.b/s.b}};
  return {multiply(kBradfordInv, multiply(diagonal, kBradford)), ColorError::none};
}
Vec3 apply_d65_to_d65_identity(Vec3 x) noexcept { return x; }
}  // namespace cinema::color
