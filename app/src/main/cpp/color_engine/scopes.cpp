#include "scopes.hpp"
#include <algorithm>
#include <cmath>
#include <limits>

namespace cinema::color {
Result<ScopeResult> compute_scopes(std::span<const Vec3> pixels,ScopeConfig cfg) {
  if(cfg.waveform_width==0||cfg.waveform_height==0||cfg.waveform_width>4096||cfg.waveform_height>4096||cfg.histogram_bins<2||cfg.histogram_bins>65536) return {{},ColorError::invalid_argument};
  ScopeResult out; out.width=cfg.waveform_width; out.height=cfg.waveform_height;
  out.waveform.assign(static_cast<std::size_t>(out.width)*out.height,0); out.histogram.assign(cfg.histogram_bins,0);
  for(std::size_t i=0;i<pixels.size();++i) {
    const Vec3 p=pixels[i]; if(!std::isfinite(p.r+p.g+p.b)) return {{},ColorError::non_finite};
    const float l=cfg.use_rec709_luma?0.2126F*p.r+0.7152F*p.g+0.0722F*p.b:(p.r+p.g+p.b)/3.0F;
    const float xn=pixels.size()<=1?0.0F:static_cast<float>(i%out.width)/static_cast<float>(out.width);
    const auto x=std::min(out.width-1,static_cast<std::uint32_t>(xn*static_cast<float>(out.width)));
    const float yn=std::clamp(l,0.0F,1.0F);
    const auto y=out.height-1-std::min(out.height-1,static_cast<std::uint32_t>(yn*static_cast<float>(out.height-1)));
    auto& point=out.waveform[static_cast<std::size_t>(y)*out.width+x]; if(point<std::numeric_limits<std::uint32_t>::max()) ++point;
    const auto bin=std::min(cfg.histogram_bins-1,static_cast<std::uint32_t>(yn*static_cast<float>(cfg.histogram_bins-1)));
    ++out.histogram[bin];
    if(p.r<0.0F||p.r>1.0F) ++out.channel_clips[0];
    if(p.g<0.0F||p.g>1.0F) ++out.channel_clips[1];
    if(p.b<0.0F||p.b>1.0F) ++out.channel_clips[2];
  }
  return {std::move(out),ColorError::none};
}
}  // namespace cinema::color
