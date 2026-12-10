#include "media_color_prober.hpp"
#include <array>
#include <algorithm>
#include <string_view>
#include <cstddef>
#include <cstdint>
#include <cstring>
#include <limits>

namespace cinema::color {
namespace {
constexpr std::size_t kMaxInput=64U*1024U*1024U;
std::uint32_t be32(const std::uint8_t* p) noexcept { return (std::uint32_t(p[0])<<24U)|(std::uint32_t(p[1])<<16U)|(std::uint32_t(p[2])<<8U)|p[3]; }
std::uint16_t be16(const std::uint8_t* p) noexcept { return static_cast<std::uint16_t>((std::uint16_t(p[0])<<8U)|p[1]); }
bool type(const std::uint8_t* p,const char* s) noexcept { return std::memcmp(p,s,4)==0; }
struct WalkState { MediaColorMetadata meta{}; std::size_t boxes{}; bool malformed{}; };
void walk(std::span<const std::uint8_t> data,std::size_t begin,std::size_t end,unsigned depth,WalkState& state) noexcept {
  if(depth>12||begin>end||end>data.size()) { state.malformed=true; return; }
  std::size_t p=begin;
  while(p<end) {
    if(++state.boxes>100000||end-p<8) { state.malformed=true; return; }
    const auto* h=data.data()+p; const std::uint32_t s32=be32(h); const std::uint8_t* name=h+4;
    std::uint64_t size=s32; std::size_t header=8;
    if(s32==1) { if(end-p<16) { state.malformed=true; return; } size=(std::uint64_t(be32(h+8))<<32U)|be32(h+12); header=16; }
    else if(s32==0) size=end-p;
    if(size<header||size>end-p) { state.malformed=true; return; }
    const std::size_t box_end=p+static_cast<std::size_t>(size); const auto* payload=h+header; const std::size_t payload_size=static_cast<std::size_t>(size)-header;
    if(type(name,"colr")&&payload_size>=4&&type(payload,"nclx")) {
      if(payload_size<11) { state.malformed=true; return; }
      state.meta.primaries=be16(payload+4); state.meta.transfer=be16(payload+6); state.meta.matrix=be16(payload+8);
      state.meta.full_range=(payload[10]&0x80U)!=0; state.meta.has_nclx=true;
    } else if(type(name,"ispe")) {
      if(payload_size<12||payload[0]!=0) { state.malformed=true; return; }
      state.meta.width=be32(payload+4); state.meta.height=be32(payload+8);
    } else if(type(name,"hvcC")) {
      if(payload_size<19||payload[0]!=1) { state.malformed=true; return; }
      state.meta.codec_profile_idc=payload[1]&0x1fU;
      state.meta.chroma_format_idc=payload[16]&0x03U;
      state.meta.bit_depth=static_cast<std::uint8_t>(8U+(payload[17]&0x07U));
      if(state.meta.chroma_format_idc<1||state.meta.chroma_format_idc>3||state.meta.bit_depth<8||state.meta.bit_depth>15) { state.malformed=true; return; }
    } else if(type(name,"av1C")) {
      if(payload_size<4||(payload[0]&0x80U)==0||(payload[0]&0x7fU)!=1) { state.malformed=true; return; }
      state.meta.codec_profile_idc=(payload[1]>>5U)&0x07U;
      const bool high_bit_depth=(payload[2]&0x40U)!=0;
      const bool twelve_bit=(payload[2]&0x80U)!=0;
      state.meta.bit_depth=twelve_bit?12U:(high_bit_depth?10U:8U);
      const bool mono=(payload[3]&0x10U)!=0;
      const bool sub_x=(payload[3]&0x08U)!=0;
      const bool sub_y=(payload[3]&0x04U)!=0;
      state.meta.chroma_format_idc=mono?0U:(!sub_x?3U:(!sub_y?2U:1U));
    } else if(type(name,"mdcv")) {
      if(payload_size<24) { state.malformed=true; return; }
      state.meta.has_mastering_display_metadata=true;
    } else if(type(name,"clli")) {
      if(payload_size<4) { state.malformed=true; return; }
      state.meta.has_content_light_metadata=true;
    } else if(type(name,"dvcC")||type(name,"dvvC")) {
      if(payload_size<4) { state.malformed=true; return; }
      state.meta.has_dolby_vision_configuration=true;
    }
    // stsd is a FullBox containing sample-entry boxes. Visual sample entries have a
    // fixed 78-byte payload before their child boxes (including colr/nclx).
    if(type(name,"stsd")) {
      if(payload_size<8) { state.malformed=true; return; }
      const std::uint32_t entries=be32(payload+4);
      if(entries>1024) { state.malformed=true; return; }
      std::size_t entry=p+header+8;
      for(std::uint32_t i=0;i<entries;++i) {
        if(entry>box_end||box_end-entry<8) { state.malformed=true; return; }
        const auto* eh=data.data()+entry;
        const std::uint32_t entry_size=be32(eh);
        if(entry_size<8||entry_size>box_end-entry) { state.malformed=true; return; }
        const bool visual=type(eh+4,"avc1")||type(eh+4,"avc3")||type(eh+4,"hvc1")||type(eh+4,"hev1")||type(eh+4,"mp4v");
        if(visual) {
          if(entry_size<86) { state.malformed=true; return; }
          walk(data,entry+86,entry+entry_size,depth+1,state);
          if(state.malformed)return;
        }
        entry+=entry_size;
      }
      if(entry!=box_end) { state.malformed=true; return; }
    }
    // Traverse known ISO BMFF containers. meta carries a FullBox header before children.
    const bool container=type(name,"moov")||type(name,"trak")||type(name,"mdia")||type(name,"minf")||type(name,"stbl")||type(name,"meta")||type(name,"iprp")||type(name,"ipco")||type(name,"edts")||type(name,"udta");
    if(container) {
      std::size_t child_begin=p+header;
      if(type(name,"meta")) { if(payload_size<4) { state.malformed=true; return; } child_begin+=4; }
      walk(data,child_begin,box_end,depth+1,state); if(state.malformed)return;
    }
    p=box_end;
  }
}
}  // namespace
TransferDetection resolve_cicp_transfer(std::uint16_t code) noexcept {
  switch (code) {
    case 1: return {TransferFunction::bt709, DetectionConfidence::codec_cicp};
    case 8: return {TransferFunction::linear, DetectionConfidence::codec_cicp};
    case 13: return {TransferFunction::srgb, DetectionConfidence::codec_cicp};
    case 16: return {TransferFunction::pq_st2084, DetectionConfidence::codec_cicp};
    case 18: return {TransferFunction::hlg, DetectionConfidence::codec_cicp};
    default: return {TransferFunction::lut_required, DetectionConfidence::unknown};
  }
}
PrimariesDetection resolve_cicp_primaries(std::uint16_t code) noexcept {
  switch (code) {
    case 1: return {ColorPrimaries::rec709, DetectionConfidence::codec_cicp};
    case 9: return {ColorPrimaries::rec2020, DetectionConfidence::codec_cicp};
    case 12: return {ColorPrimaries::display_p3, DetectionConfidence::codec_cicp};
    default: return {ColorPrimaries::custom, DetectionConfidence::unknown};
  }
}

Result<MediaColorMetadata> probe_iso_bmff_color(std::span<const std::uint8_t> bytes) noexcept {
  if(bytes.size()<8||bytes.size()>kMaxInput) return {{},ColorError::size_limit};
  WalkState state; walk(bytes,0,bytes.size(),0,state);
  if(state.malformed) return {{},ColorError::malformed_input};
  const auto contains=[&](std::string_view text) noexcept {
    return text.size()<=bytes.size() && std::search(bytes.begin(),bytes.end(),text.begin(),text.end())!=bytes.end();
  };
  const auto mark=[&](LogProfile profile, ColorPrimaries gamut, const char* evidence, bool lut=false) noexcept {
    state.meta.log_profile=profile; state.meta.log_primaries=gamut; state.meta.has_log_profile=true;
    state.meta.requires_input_lut=lut; state.meta.log_confidence=DetectionConfidence::exact_container_tag;
    std::strncpy(state.meta.evidence.data(),evidence,state.meta.evidence.size()-1);
  };
  const bool canon_uuid=contains(std::string_view("\x85\xc0\xb6\x87\x82\x0f\x11\xe0\x81\x11\xf4\xce\x46\x2b\x6a\x48",16));
  if(canon_uuid&&contains("CNOP")) {
    if(contains("CNLG")) mark(LogProfile::canon_log,ColorPrimaries::canon_cinema_gamut,"Canon UUID/CNOP/CNLG");
    else if(contains("CNLC")) mark(LogProfile::canon_log3,ColorPrimaries::canon_cinema_gamut,"Canon UUID/CNOP/CNLC");
    else mark(LogProfile::canon_log2,ColorPrimaries::canon_cinema_gamut,"Canon UUID/CNOP");
  } else if(contains("CaptureGammaEquation")&&contains("S-Log3")) mark(LogProfile::sony_slog3,ColorPrimaries::sony_s_gamut3,"Sony NRTM CaptureGammaEquation S-Log3");
  else if(contains("CaptureGammaEquation")&&contains("S-Log2")) mark(LogProfile::sony_slog2,ColorPrimaries::sony_s_gamut3,"Sony NRTM CaptureGammaEquation S-Log2");
  else if(contains("D-Log M")) mark(LogProfile::dji_dlog_m,ColorPrimaries::custom,"DJI D-Log M marker",true);
  else if(contains("Samsung Log")) mark(LogProfile::samsung_log,ColorPrimaries::custom,"Samsung Log marker",true);
  else if(contains("F-Log2")) mark(LogProfile::fuji_flog2,ColorPrimaries::fuji_gamut_c,"F-Log2 metadata");
  else if(contains("F-Log")) mark(LogProfile::fuji_flog,ColorPrimaries::fuji_gamut,"F-Log metadata");
  else if(contains("D-Log")) mark(LogProfile::dji_dlog,ColorPrimaries::dji_gamut,"DJI D-Log metadata");
  else if(contains("V-Log")) mark(LogProfile::panasonic_vlog,ColorPrimaries::custom,"Panasonic V-Log metadata");
  else if(contains("Apple Log 2")) mark(LogProfile::apple_log2,ColorPrimaries::apple_wide_gamut,"Apple logs metadata");
  else if(contains("Apple Log")) mark(LogProfile::apple_log,ColorPrimaries::rec2020,"Apple logs metadata");
  return {state.meta,ColorError::none};
}
}  // namespace cinema::color
