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

Result<Mat3> rgb_to_xyz_d65(Chromaticity r, Chromaticity g, Chromaticity b, Chromaticity w) noexcept {
  const auto valid=[](Chromaticity c){ return std::isfinite(c.x)&&std::isfinite(c.y)&&std::fabs(c.y)>1.0e-6F; };
  if(!valid(r)||!valid(g)||!valid(b)||!valid(w)) return {{},ColorError::invalid_argument};
  const Mat3 prim{{r.x/r.y,g.x/g.y,b.x/b.y, 1.0F,1.0F,1.0F,
                   (1-r.x-r.y)/r.y,(1-g.x-g.y)/g.y,(1-b.x-b.y)/b.y}};
  const auto inv=inverse(prim); if(!inv) return {{},inv.error};
  const Vec3 white{w.x/w.y,1.0F,(1.0F-w.x-w.y)/w.y};
  const Vec3 scales=inv.value.apply(white);
  Mat3 out=prim;
  for(int row=0;row<3;++row) { out.v[row*3]*=scales.r; out.v[row*3+1]*=scales.g; out.v[row*3+2]*=scales.b; }
  return {out,ColorError::none};
}
Result<Mat3> rgb_to_xyz_d65(ColorPrimaries p) noexcept {
  switch(p) {
    case ColorPrimaries::apple_wide_gamut: return rgb_to_xyz_d65({.725F,.301F},{.221F,.814F},{.068F,-.076F});
    case ColorPrimaries::davinci_wide_gamut: return rgb_to_xyz_d65({.8000F,.3130F},{.1682F,.9877F},{.0790F,-.1155F});
    case ColorPrimaries::rec709: return {rec709_to_xyz_d65(),ColorError::none};
    case ColorPrimaries::rec2020: return {rec2020_to_xyz_d65(),ColorError::none};
    case ColorPrimaries::display_p3: return rgb_to_xyz_d65({.680F,.320F},{.265F,.690F},{.150F,.060F});
    default: return {{},ColorError::unsupported_profile};
  }
}
Result<Mat3> primaries_to_primaries(ColorPrimaries source, ColorPrimaries destination) noexcept {
  const auto a=rgb_to_xyz_d65(source), b=rgb_to_xyz_d65(destination);
  if(!a) return {{},a.error};
  if(!b) return {{},b.error};
  const auto bi=inverse(b.value); if(!bi) return {{},bi.error};
  return {multiply(bi.value,a.value),ColorError::none};
}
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
