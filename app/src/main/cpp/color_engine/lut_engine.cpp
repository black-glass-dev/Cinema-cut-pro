#include "lut_engine.hpp"
#include "sha256.hpp"
#include <algorithm>
#include <cmath>
#include <sstream>
#include <utility>
#include <string>

namespace cinema::color {
namespace {
constexpr std::size_t kMaxTextBytes=64U*1024U*1024U;
bool valid(Vec3 v) noexcept { return std::isfinite(v.r)&&std::isfinite(v.g)&&std::isfinite(v.b); }
Vec3 at(const std::vector<Vec3>& d,std::uint32_t n,int r,int g,int b) noexcept {
  r=std::clamp(r,0,static_cast<int>(n)-1);g=std::clamp(g,0,static_cast<int>(n)-1);b=std::clamp(b,0,static_cast<int>(n)-1);
  return d[(static_cast<std::size_t>(b)*n+static_cast<std::size_t>(g))*n+static_cast<std::size_t>(r)];
}
}  // namespace

Result<CubeLut> CubeLut::parse(std::string_view text) {
  if (text.empty()||text.size()>kMaxTextBytes) return {{},ColorError::size_limit};
  CubeLut lut; lut.content_hash=sha256_hex(text);
  std::uint32_t n1=0,n3=0; std::vector<Vec3> rows;
  std::istringstream input{std::string(text)}; std::string line;
  while(std::getline(input,line)) {
    const auto comment=line.find('#'); if(comment!=std::string::npos) line.resize(comment);
    std::istringstream row(line); std::string token; if(!(row>>token)) continue;
    if(token=="TITLE") { std::getline(row,lut.title); const auto first=lut.title.find_first_not_of(" \t\""); if(first==std::string::npos) lut.title.clear(); else lut.title=lut.title.substr(first,lut.title.find_last_not_of(" \t\"")-first+1); continue; }
    if(token=="LUT_1D_SIZE"||token=="LUT_3D_SIZE") {
      std::uint32_t size{}; if(!(row>>size)||size==0) return {{},ColorError::malformed_input};
      if(token=="LUT_1D_SIZE") { if(size>65536U||n1) return {{},ColorError::size_limit}; n1=size; }
      else { if(size>65U||n3) return {{},ColorError::size_limit}; n3=size; lut.size_3d=size; }
      continue;
    }
    if(token=="DOMAIN_MIN"||token=="DOMAIN_MAX") {
      Vec3 v{}; if(!(row>>v.r>>v.g>>v.b)||!valid(v)) return {{},ColorError::malformed_input};
      (token=="DOMAIN_MIN"?lut.domain_min:lut.domain_max)=v; continue;
    }
    if(token=="LUT_1D_INPUT_RANGE") return {{},ColorError::unsupported_profile};
    // Numeric records are exactly three finite components; unknown directives are rejected.
    float r{},g{},b{}; try { std::size_t used{}; r=std::stof(token,&used); if(used!=token.size()||!(row>>g>>b)||!valid({r,g,b})) return {{},ColorError::malformed_input}; } catch(...) { return {{},ColorError::malformed_input}; }
    std::string extra; if(row>>extra) return {{},ColorError::malformed_input};
    rows.push_back({r,g,b});
    if(rows.size()>static_cast<std::size_t>(65536U)+65U*65U*65U) return {{},ColorError::size_limit};
  }
  if((n1==0&&n3==0)||lut.domain_max.r<=lut.domain_min.r||lut.domain_max.g<=lut.domain_min.g||lut.domain_max.b<=lut.domain_min.b) return {{},ColorError::malformed_input};
  const std::size_t expected=static_cast<std::size_t>(n1)+static_cast<std::size_t>(n3)*n3*n3;
  if(rows.size()!=expected) return {{},ColorError::malformed_input};
  lut.one_d.assign(rows.begin(),rows.begin()+n1);
  lut.three_d.assign(rows.begin()+n1,rows.end());
  return {std::move(lut),ColorError::none};
}

Vec3 tetrahedral_sample(const std::vector<Vec3>& cube,std::uint32_t n,Vec3 c) noexcept {
  if(n<2||cube.size()!=static_cast<std::size_t>(n)*n*n||!valid(c)) return {};
  const float x=std::clamp(c.r,0.0F,1.0F)*static_cast<float>(n-1), y=std::clamp(c.g,0.0F,1.0F)*static_cast<float>(n-1), z=std::clamp(c.b,0.0F,1.0F)*static_cast<float>(n-1);
  const int ix=static_cast<int>(x),iy=static_cast<int>(y),iz=static_cast<int>(z);
  const float fx=x-static_cast<float>(ix),fy=y-static_cast<float>(iy),fz=z-static_cast<float>(iz);
  const Vec3 c000=at(cube,n,ix,iy,iz),c111=at(cube,n,ix+1,iy+1,iz+1);
  if(fx>=fy) {
    if(fy>=fz) { const auto c100=at(cube,n,ix+1,iy,iz),c110=at(cube,n,ix+1,iy+1,iz); return c000 + (c100-c000)*fx + (c110-c100)*fy + (c111-c110)*fz; }
    if(fx>=fz) { const auto c100=at(cube,n,ix+1,iy,iz),c101=at(cube,n,ix+1,iy,iz+1); return c000 + (c100-c000)*fx + (c101-c100)*fz + (c111-c101)*fy; }
    const auto c001=at(cube,n,ix,iy,iz+1),c101=at(cube,n,ix+1,iy,iz+1); return c000 + (c001-c000)*fz + (c101-c001)*fx + (c111-c101)*fy;
  }
  if(fx>=fz) { const auto c010=at(cube,n,ix,iy+1,iz),c110=at(cube,n,ix+1,iy+1,iz); return c000 + (c010-c000)*fy + (c110-c010)*fx + (c111-c110)*fz; }
  if(fy>=fz) { const auto c010=at(cube,n,ix,iy+1,iz),c011=at(cube,n,ix,iy+1,iz+1); return c000 + (c010-c000)*fy + (c011-c010)*fz + (c111-c011)*fx; }
  const auto c001=at(cube,n,ix,iy,iz+1),c011=at(cube,n,ix,iy+1,iz+1); return c000 + (c001-c000)*fz + (c011-c001)*fy + (c111-c011)*fx;
}

Result<Vec3> CubeLut::apply(Vec3 input) const noexcept {
  if(!valid(input)||!valid(domain_min)||!valid(domain_max)) return {{},ColorError::non_finite};
  Vec3 c{(input.r-domain_min.r)/(domain_max.r-domain_min.r),(input.g-domain_min.g)/(domain_max.g-domain_min.g),(input.b-domain_min.b)/(domain_max.b-domain_min.b)};
  if(!one_d.empty()) {
    const auto sample=[&](float v,std::size_t channel) { const float x=std::clamp(v,0.0F,1.0F)*static_cast<float>(one_d.size()-1); const auto i=static_cast<std::size_t>(x); const auto j=std::min(i+1,one_d.size()-1); const float f=x-static_cast<float>(i); const float a=channel==0?one_d[i].r:channel==1?one_d[i].g:one_d[i].b; const float b=channel==0?one_d[j].r:channel==1?one_d[j].g:one_d[j].b; return a+(b-a)*f; };
    c={sample(c.r,0),sample(c.g,1),sample(c.b,2)};
  }
  if(size_3d>0) c=tetrahedral_sample(three_d,size_3d,c);
  return {c,ColorError::none};
}
}  // namespace cinema::color
