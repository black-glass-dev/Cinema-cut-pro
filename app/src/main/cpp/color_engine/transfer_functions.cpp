#include "transfer_functions.hpp"

#include <cmath>
#include <algorithm>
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
constexpr float kHlgC = 0.55991073F;
constexpr float kDiA = 0.0075F;
constexpr float kDiB = 7.0F;
constexpr float kDiC = 0.07329248F;
constexpr float kDiM = 10.44426855F;
constexpr float kDiLinearCut = 0.00262409F;
constexpr float kDiLogCut = 0.02740668F;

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
  constexpr float kD = 171.2102946929F;
  if (x < 0.01125F) return (x * (kD - 95.0F) / 0.01125F + 95.0F) / 1023.0F;
  return (420.0F + 261.5F * std::log10((x + 0.01F) / 0.19F)) / 1023.0F;
}
float decode_sony_slog3(float code) noexcept {
  const float cv = code * 1023.0F;
  constexpr float kD = 171.2102946929F;
  if (cv < kD) return (cv - 95.0F) * 0.01125F / (kD - 95.0F);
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


float encode_sony_slog2(float x) noexcept { const float r=x/0.9F; const float v=r<0.0F?(r*3.53881278538813F+0.030001222851889303F):(0.432699F*std::log10(155.0F*r/219.0F+0.037584F)+0.646596F); return v*(876.0F/1023.0F)+(64.0F/1023.0F); }
float decode_sony_slog2(float code) noexcept { const float u=(code-64.0F/1023.0F)/(876.0F/1023.0F); const float r=u<0.030001222851889303F?(u-0.030001222851889303F)/3.53881278538813F:219.0F*(std::pow(10.0F,(u-0.646596F)/0.432699F)-0.037584F)/155.0F; return r*0.9F; }
float encode_apple_log(float x) noexcept { constexpr float r0=-0.05641088F,rt=0.01F,c=47.28711236F,b=0.00964052F,g=0.08550479F,d=0.69336945F; if(x<r0)return 0.0F; if(x<rt)return c*(x-r0)*(x-r0); return g*std::log2(x+b)+d; }
float decode_apple_log(float v) noexcept { constexpr float r0=-0.05641088F,rt=0.01F,c=47.28711236F,b=0.00964052F,g=0.08550479F,d=0.69336945F; constexpr float pt=c*(rt-r0)*(rt-r0); if(v<=0.0F)return r0; if(v<pt)return std::sqrt(v/c)+r0; return std::exp2((v-d)/g)-b; }
float encode_canon_log(float x) noexcept { const float r=x/0.9F; const float ire=r<0?(-0.529136F*std::log10(1-10.1596F*r)+0.0730597F):(0.529136F*std::log10(1+10.1596F*r)+0.0730597F); return (ire*876+64)/1023; }
float decode_canon_log(float v) noexcept { const float ire=(v*1023-64)/876; const float r=ire<0.0730597F?-(std::pow(10.0F,(0.0730597F-ire)/0.529136F)-1)/10.1596F:(std::pow(10.0F,(ire-0.0730597F)/0.529136F)-1)/10.1596F; return r*0.9F; }
float encode_canon_log2(float x) noexcept { const float r=x/0.9F; return r<0?(-0.24136077F*std::log10(1-87.099375F*r)+0.092864125F):(0.24136077F*std::log10(1+87.099375F*r)+0.092864125F); }
float decode_canon_log2(float v) noexcept { const float r=v<0.092864125F?-(std::pow(10.0F,(0.092864125F-v)/0.24136077F)-1)/87.099375F:(std::pow(10.0F,(v-0.092864125F)/0.24136077F)-1)/87.099375F; return r*0.9F; }
float encode_canon_log3(float x) noexcept { const float r=x/0.9F; if(r<-.014F)return -.36726845F*std::log10(1-14.98325F*r)+.12783901F; if(r<=.014F)return 1.9754798F*r+.12512219F; return .36726845F*std::log10(1+14.98325F*r)+.12240537F; }
float decode_canon_log3(float v) noexcept { float r{}; if(v<.097465473F)r=-(std::pow(10.0F,(.12783901F-v)/.36726845F)-1)/14.98325F; else if(v<=.15277891F)r=(v-.12512219F)/1.9754798F; else r=(std::pow(10.0F,(v-.12240537F)/.36726845F)-1)/14.98325F; return r*.9F; }
float encode_arri_logc3_ei800(float x) noexcept { return x<.010591F?5.367655F*x+.092809F:.247190F*std::log10(5.555556F*x+.052272F)+.385537F; }
float decode_arri_logc3_ei800(float v) noexcept { constexpr float cut=5.367655F*.010591F+.092809F; return v<cut?(v-.092809F)/5.367655F:(std::pow(10.0F,(v-.385537F)/.247190F)-.052272F)/5.555556F; }
float encode_arri_logc4(float x) noexcept { constexpr double a=(262144.0-16)/117.45,b=(1023.0-95)/1023,c=95.0/1023; const double s=7*std::log(2.0)*std::exp2(7-14*c/b)/(a*b),t=(std::exp2(14*(-c/b)+6)-64)/a,xd=x; return static_cast<float>(xd<t?(xd-t)/s:((std::log2(a*xd+64)-6)/14)*b+c); }
float decode_arri_logc4(float v) noexcept { constexpr double a=(262144.0-16)/117.45,b=(1023.0-95)/1023,c=95.0/1023; const double s=7*std::log(2.0)*std::exp2(7-14*c/b)/(a*b),t=(std::exp2(14*(-c/b)+6)-64)/a,vd=v; return static_cast<float>(vd<0?vd*s+t:(std::exp2(14*(vd-c)/b+6)-64)/a); }
float encode_fuji_flog(float x) noexcept { return x<.00089F?8.735631F*x+.092864F:.344676F*std::log10(.555556F*x+.009468F)+.790453F; }
float decode_fuji_flog(float v) noexcept { return v<.1005377752F?(v-.092864F)/8.735631F:(std::pow(10.0F,(v-.790453F)/.344676F)-.009468F)/.555556F; }
float encode_fuji_flog2(float x) noexcept { return x<.000889F?8.799461F*x+.092864F:.245281F*std::log10(5.555556F*x+.064829F)+.384316F; }
float decode_fuji_flog2(float v) noexcept { return v<.100686685370811F?(v-.092864F)/8.799461F:(std::pow(10.0F,(v-.384316F)/.245281F)-.064829F)/5.555556F; }
float encode_nikon_nlog(float x) noexcept { constexpr float a=619.0F/1023,b=150.0F/1023,c=650.0F/1023,d=.0075F; return x>.328F?b*std::log(x)+a:c*std::cbrt(x+d); }
float decode_nikon_nlog(float v) noexcept { constexpr float a=619.0F/1023,b=150.0F/1023,c=650.0F/1023,d=.0075F; if(v>452.0F/1023)return std::exp((v-a)/b); const float t=v/c; return t*t*t-d; }
float encode_dji_dlog(float x) noexcept { return x<=.0078F?6.025F*x+.0929F:.256663F*std::log10(x*.9892F+.0108F)+.584555F; }
float decode_dji_dlog(float v) noexcept { return v<=.14F?(v-.0929F)/6.025F:(std::pow(10.0F,(v-.584555F)/.256663F)-.0108F)/.9892F; }
float encode_red_log3g10(float x) noexcept { return x<-.01F?(x+.01F)*15.1927F:.224282F*std::log10((x+.01F)*155.975327F+1); }
float decode_red_log3g10(float v) noexcept { return v<0?v/15.1927F-.01F:(std::pow(10.0F,v/.224282F)-1)/155.975327F-.01F; }
float encode_blackmagic_film_gen5(float x) noexcept { constexpr float a=.08692876065491224F,b=.005494072432257808F,c=.5300133392291939F,d=8.283605932402494F,e=.09246575342465753F; return x<.005F?d*x+e:a*std::log(x+b)+c; }
float decode_blackmagic_film_gen5(float v) noexcept { constexpr float a=.08692876065491224F,b=.005494072432257808F,c=.5300133392291939F,d=8.283605932402494F,e=.09246575342465753F; return v<d*.005F+e?(v-e)/d:std::exp((v-c)/a)-b; }
float encode_acescct(float x) noexcept { return x<=.0078125F?10.5402377416545F*x+.0729055341958355F:(std::log2(x)+9.72F)/17.52F; }
float decode_acescct(float v) noexcept { return v<=.155251141552511F?(v-.0729055341958355F)/10.5402377416545F:std::exp2(v*17.52F-9.72F); }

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
    case TransferFunction::apple_log: case TransferFunction::apple_log2: return {encode_apple_log(x), ColorError::none};
    case TransferFunction::canon_log: return {encode_canon_log(x), ColorError::none};
    case TransferFunction::canon_log2: return {encode_canon_log2(x), ColorError::none};
    case TransferFunction::canon_log3: return {encode_canon_log3(x), ColorError::none};
    case TransferFunction::arri_logc3_ei800: return {encode_arri_logc3_ei800(x), ColorError::none};
    case TransferFunction::arri_logc4: return {encode_arri_logc4(x), ColorError::none};
    case TransferFunction::sony_slog2: return {encode_sony_slog2(x), ColorError::none};
    case TransferFunction::fuji_flog: return {encode_fuji_flog(x), ColorError::none};
    case TransferFunction::fuji_flog2: return {encode_fuji_flog2(x), ColorError::none};
    case TransferFunction::nikon_nlog: return {encode_nikon_nlog(x), ColorError::none};
    case TransferFunction::dji_dlog: return {encode_dji_dlog(x), ColorError::none};
    case TransferFunction::red_log3g10: return {encode_red_log3g10(x), ColorError::none};
    case TransferFunction::blackmagic_film_gen5: return {encode_blackmagic_film_gen5(x), ColorError::none};
    case TransferFunction::acescct: return {encode_acescct(x), ColorError::none};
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
    case TransferFunction::apple_log: case TransferFunction::apple_log2: return {decode_apple_log(x), ColorError::none};
    case TransferFunction::canon_log: return {decode_canon_log(x), ColorError::none};
    case TransferFunction::canon_log2: return {decode_canon_log2(x), ColorError::none};
    case TransferFunction::canon_log3: return {decode_canon_log3(x), ColorError::none};
    case TransferFunction::arri_logc3_ei800: return {decode_arri_logc3_ei800(x), ColorError::none};
    case TransferFunction::arri_logc4: return {decode_arri_logc4(x), ColorError::none};
    case TransferFunction::sony_slog2: return {decode_sony_slog2(x), ColorError::none};
    case TransferFunction::fuji_flog: return {decode_fuji_flog(x), ColorError::none};
    case TransferFunction::fuji_flog2: return {decode_fuji_flog2(x), ColorError::none};
    case TransferFunction::nikon_nlog: return {decode_nikon_nlog(x), ColorError::none};
    case TransferFunction::dji_dlog: return {decode_dji_dlog(x), ColorError::none};
    case TransferFunction::red_log3g10: return {decode_red_log3g10(x), ColorError::none};
    case TransferFunction::blackmagic_film_gen5: return {decode_blackmagic_film_gen5(x), ColorError::none};
    case TransferFunction::acescct: return {decode_acescct(x), ColorError::none};
    case TransferFunction::lut_required: return {{}, ColorError::unsupported_profile};
  }
  return {{}, ColorError::unsupported_profile};
}
}  // namespace cinema::color
