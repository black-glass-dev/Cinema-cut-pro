#include "hevc_sps_probe.hpp"
#include <vector>
namespace cinema::color {
namespace {
constexpr std::size_t kMaxConfig = 1U << 20;
struct Bits {
  const std::vector<std::uint8_t>& b; std::size_t bit{};
  bool read(unsigned n, std::uint32_t& out) noexcept {
    if(n>32 || bit+n>b.size()*8U) return false;
    out=0;
    for(unsigned i=0;i<n;++i,++bit) out=(out<<1U)|((b[bit/8U]>>(7U-bit%8U))&1U);
    return true;
  }
  bool ue(std::uint32_t& out) noexcept {
    unsigned zeros=0; std::uint32_t v=0;
    for(;;) { if(!read(1,v)) return false; if(v) break; if(++zeros>31) return false; }
    std::uint32_t suffix=0; if(zeros&&!read(zeros,suffix)) return false;
    out=((std::uint32_t{1}<<zeros)-1U)+suffix; return true;
  }
  bool skip(std::size_t n) noexcept { if(n>b.size()*8U-bit) return false; bit+=n; return true; }
};
bool parseSps(std::span<const std::uint8_t> nal, int& luma, int& chroma) {
  if(nal.size()<3 || ((nal[0]>>1U)&0x3fU)!=33U) return false;
  std::vector<std::uint8_t> rbsp; rbsp.reserve(nal.size()-2);
  unsigned zeros=0;
  for(std::size_t i=2;i<nal.size();++i) {
    const auto x=nal[i]; if(zeros>=2 && x==3) { zeros=0; continue; }
    rbsp.push_back(x); zeros=x==0?zeros+1:0;
  }
  Bits bits{rbsp}; std::uint32_t sub=0, tmp=0;
  if(!bits.skip(4)||!bits.read(3,sub)||!bits.skip(1)) return false;
  if(!bits.skip(96)) return false; // general profile_tier_level including level_idc
  bool profile[7]{}, level[7]{};
  for(std::uint32_t i=0;i<sub;++i) { if(!bits.read(1,tmp)) return false; profile[i]=tmp!=0; if(!bits.read(1,tmp)) return false; level[i]=tmp!=0; }
  if(sub>0) for(std::uint32_t i=sub;i<8;++i) if(!bits.skip(2)) return false;
  for(std::uint32_t i=0;i<sub;++i) { if(profile[i]&&!bits.skip(88)) return false; if(level[i]&&!bits.skip(8)) return false; }
  std::uint32_t id=0, chromaFormat=0, width=0, height=0, flag=0, bdL=0, bdC=0;
  if(!bits.ue(id)||!bits.ue(chromaFormat)||chromaFormat>3) return false;
  if(chromaFormat==3&&!bits.skip(1)) return false;
  if(!bits.ue(width)||!bits.ue(height)||width==0||height==0||!bits.read(1,flag)) return false;
  if(flag) for(int i=0;i<4;++i) if(!bits.ue(tmp)) return false;
  if(!bits.ue(bdL)||!bits.ue(bdC)||bdL>7||bdC>7) return false;
  luma=8+static_cast<int>(bdL); chroma=8+static_cast<int>(bdC); return true;
}
}
HevcSpsDepthProbe parse_hvcc_sps_depth(std::span<const std::uint8_t> data) noexcept {
  HevcSpsDepthProbe out{};
  if(data.size()<23||data.size()>kMaxConfig||data[0]!=1) { out.malformed=true; return out; }
  out.configuration_profile_idc=data[1]&0x1fU;
  std::size_t p=23; const unsigned arrays=data[22];
  for(unsigned a=0;a<arrays;++a) {
    if(data.size()-p<3) { out.malformed=true; return out; }
    const unsigned type=data[p++]&0x3fU; const unsigned count=(unsigned(data[p])<<8U)|data[p+1]; p+=2;
    for(unsigned n=0;n<count;++n) {
      if(data.size()-p<2) { out.malformed=true; return out; }
      const std::size_t size=(std::size_t(data[p])<<8U)|data[p+1]; p+=2;
      if(size==0||size>65535||size>data.size()-p) { out.malformed=true; return out; }
      if(type==33) {
        int l=0,c=0;
        if(!parseSps(data.subspan(p,size),l,c)) { out.malformed=true; return out; }
        if(!out.found) { out.luma_bit_depth=l; out.chroma_bit_depth=c; out.found=true; }
        else if(out.luma_bit_depth!=l||out.chroma_bit_depth!=c) out.conflicting=true;
      }
      p+=size;
    }
  }
  if(p>data.size()) out.malformed=true;
  return out;
}
}
