#include "color_matrices.hpp"
#include "grade_processor_cpu.hpp"
#include "lut_engine.hpp"
#include "media_color_prober.hpp"
#include "hevc_sps_probe.hpp"
#include "scopes.hpp"
#include "sha256.hpp"
#include "transfer_functions.hpp"
#include <cmath>
#include <cstdlib>
#include <iostream>
#include <limits>
#include <string>
#include <sstream>
#include <vector>

using namespace cinema::color;
namespace {
int failures=0;
void check(bool ok,const char* name) { if(!ok) { std::cerr<<"FAIL: "<<name<<'\n'; ++failures; } }
bool near(float a,float b,float e=2e-4F) { return std::fabs(a-b)<=e; }
struct BitWriter { std::vector<std::uint8_t> bytes; unsigned used{}; void bit(unsigned v){ if(used==0) bytes.push_back(0); bytes.back()|=static_cast<std::uint8_t>((v&1U)<<(7U-used)); used=(used+1U)%8U; } void bits(std::uint32_t v,unsigned n){for(unsigned i=0;i<n;++i)bit((v>>(n-i-1U))&1U);} void ue(std::uint32_t v){const auto code=v+1U;unsigned n=0;for(auto x=code;x>1;x>>=1U)++n;for(unsigned i=0;i<n;++i)bit(0);bits(code,n+1U);} };
std::vector<std::uint8_t> synthetic_sps(unsigned depth){BitWriter w;w.bits(0,4);w.bits(0,3);w.bit(1);w.bits(0,32);w.bits(0,32);w.bits(0,32);w.ue(0);w.ue(1);w.ue(64);w.ue(48);w.bit(0);w.ue(depth-8);w.ue(depth-8);w.bit(1);std::vector<std::uint8_t> nal{0x42,0x01};nal.insert(nal.end(),w.bytes.begin(),w.bytes.end());return nal;}
std::vector<std::uint8_t> hvcc_fixture(unsigned profile,const std::vector<std::vector<std::uint8_t>>& sps){std::vector<std::uint8_t> b(23,0);b[0]=1;b[1]=static_cast<std::uint8_t>(profile);b[22]=sps.empty()?0:1;if(!sps.empty()){b.push_back(0x80|33);b.push_back(static_cast<std::uint8_t>(sps.size()>>8));b.push_back(static_cast<std::uint8_t>(sps.size()));for(const auto& n:sps){b.push_back(static_cast<std::uint8_t>(n.size()>>8));b.push_back(static_cast<std::uint8_t>(n.size()));b.insert(b.end(),n.begin(),n.end());}}return b;}
void transfer_tests() {
  check(near(encode_srgb(0.0F),0.0F)&&near(encode_srgb(1.0F),1.0F),"sRGB anchors");
  check(near(encode_srgb(0.0031308F),0.0404499F,2e-5F),"sRGB toe");
  check(near(encode_bt709(0.018F),0.0812479F,2e-4F),"BT.709 toe");
  check(near(encode_pq_nits(0.0F),0.00000073F,2e-6F),"PQ black anchor");
  check(near(encode_pq_nits(10000.0F),1.0F,2e-5F),"PQ 10000 nit anchor");
  check(near(encode_hlg(1.0F),1.0F,2e-5F),"HLG white anchor");
  for(auto t:{TransferFunction::srgb,TransferFunction::bt709,TransferFunction::bt1886,TransferFunction::hlg,TransferFunction::pq_st2084,TransferFunction::sony_slog3,TransferFunction::panasonic_vlog,TransferFunction::davinci_intermediate}) {
    for(float x:{0.0F,0.001F,0.01F,0.18F,0.5F,1.0F,2.0F}) {
      float source=x; if(t==TransferFunction::pq_st2084) source=x*10000.0F;
      const auto e=encode(t,source); const auto d=decode(t,e.value);
      if (!(static_cast<bool>(e)&&static_cast<bool>(d)&&near(source,d.value,std::max(1e-3F,std::fabs(source)*0.002F)))) std::cerr<<"transfer id="<<static_cast<unsigned>(t)<<" x="<<source<<" code="<<e.value<<" back="<<d.value<<"\n";
      check(static_cast<bool>(e)&&static_cast<bool>(d)&&near(source,d.value,std::max(1e-3F,std::fabs(source)*0.002F)),"transfer round trip");
    }
  }
  const TransferFunction new_curves[]={TransferFunction::apple_log,TransferFunction::apple_log2,TransferFunction::canon_log,TransferFunction::canon_log2,TransferFunction::canon_log3,TransferFunction::arri_logc3_ei800,TransferFunction::arri_logc4,TransferFunction::sony_slog2,TransferFunction::fuji_flog,TransferFunction::fuji_flog2,TransferFunction::nikon_nlog,TransferFunction::dji_dlog,TransferFunction::red_log3g10,TransferFunction::blackmagic_film_gen5,TransferFunction::acescct};
  for(auto t:new_curves) for(float x:{-0.02F,0.0F,0.005F,0.05F,0.18F,0.90F,1.0F,4.0F,16.0F}) {
    const auto e=encode(t,x); const auto d=decode(t,e.value);
    const float tolerance=1.0e-5F*std::max(1.0F,std::fabs(x));
    check(e&&d&&std::fabs(d.value-x)<std::max(2.0e-5F,tolerance),"official log transfer round trip");
  }
  for(float x:{0.0F,0.18F,0.90F}) {
    const float cv=encode_sony_slog3(x)*1023.0F;
    const float expected=x==0.0F?95.0F:(x==0.18F?420.0F:597.9F);
    check(near(cv,expected,0.25F),"S-Log3 CV anchor");
  }
  const float toe=0.01125F;
  check(std::fabs(encode_sony_slog3(toe-1e-6F)-encode_sony_slog3(toe+1e-6F))<2e-5F,"S-Log3 toe continuity");
  check(near(encode_apple_log(0.18F),0.48827F,1e-4F),"Apple Log middle-gray anchor");
  const struct { float (*encode)(float); float black, middle, white; const char* name; } anchors[]={
    {encode_canon_log3,128.0F,351.3F,577.5F,"C-Log3"},
    {encode_arri_logc3_ei800,94.9F,400.0F,572.3F,"LogC3"},
    {encode_arri_logc4,95.0F,284.8F,427.6F,"LogC4"},
    {encode_fuji_flog,95.0F,469.9F,705.4F,"F-Log"},
    {encode_fuji_flog2,95.0F,400.0F,570.0F,"F-Log2"},
    {encode_nikon_nlog,127.2F,372.0F,603.2F,"N-Log"},
    {encode_dji_dlog,95.0F,407.9F,586.1F,"D-Log"},
    {encode_red_log3g10,93.7F,341.0F,494.5F,"Log3G10"},
    {encode_blackmagic_film_gen5,94.6F,392.4F,533.4F,"BMDGen5"},
    {encode_acescct,74.6F,423.1F,558.7F,"ACEScct"}
  };
  for(const auto& a:anchors) { check(near(a.encode(0.0F)*1023.0F,a.black,0.25F),a.name); check(near(a.encode(0.18F)*1023.0F,a.middle,0.25F),a.name); check(near(a.encode(0.90F)*1023.0F,a.white,0.25F),a.name); }
  check(!encode(TransferFunction::lut_required,0.5F)&&encode(TransferFunction::lut_required,0.5F).error==ColorError::unsupported_profile,"unknown log explicit LUT_REQUIRED");
  check(!decode(TransferFunction::srgb,std::numeric_limits<float>::infinity()),"non-finite rejected");
  check(decode_srgb(-0.25F)<0.0F,"open-domain negative sRGB");
  check(encode_srgb(1.25F)>1.0F,"open-domain superwhite sRGB");
}
void matrix_tests() {
  const auto awg=rgb_to_xyz_d65(ColorPrimaries::apple_wide_gamut);
  const auto dwg=rgb_to_xyz_d65(ColorPrimaries::davinci_wide_gamut);
  check(static_cast<bool>(awg)&&static_cast<bool>(dwg),"vendor gamut matrix construction");
  if(awg&&dwg) {
    for(const auto* m:{&awg.value,&dwg.value}) {
      check(near(m->v[3]+m->v[4]+m->v[5],1.0F,1e-5F),"D65 Y row sum");
    }
    const auto roundtrip=primaries_to_primaries(ColorPrimaries::apple_wide_gamut,ColorPrimaries::davinci_wide_gamut);
    const auto back=primaries_to_primaries(ColorPrimaries::davinci_wide_gamut,ColorPrimaries::apple_wide_gamut);
    check(roundtrip&&back,"vendor gamut conversion matrices");
    if(roundtrip&&back) { const auto id=multiply(back.value,roundtrip.value); for(int i=0;i<9;++i) check(near(id.v[i],(i%4==0)?1.0F:0.0F,1e-5F),"gamut matrix round-trip"); }
  }
  const auto m=rec709_to_xyz_d65();
  for(Vec3 n: {Vec3{1,1,1},Vec3{0.18F,0.18F,0.18F},Vec3{4,4,4}}) { const auto xyz=m.apply(n); const auto rgb=xyz_d65_to_rec709().apply(xyz); check(near(rgb.r,n.r)&&near(rgb.g,n.g)&&near(rgb.b,n.b),"D65 neutral/matrix inverse"); }
  const auto adapt=bradford_adaptation(0.3127F,0.3290F,0.3127F,0.3290F);
  check(static_cast<bool>(adapt),"Bradford adaptation D65 valid");
  const auto w=adapt.value.apply({0.9504559F,1.0F,1.0890578F}); check(near(w.r,0.9504559F,1e-3F)&&near(w.g,1.0F,1e-3F)&&near(w.b,1.0890578F,1e-3F),"Bradford D65 neutral");
  check(!bradford_adaptation(0,0,0.3127F,0.3290F),"Bradford invalid white rejected");
}
void lut_tests() {
  const std::string cube="TITLE \"Identity\"\nLUT_1D_SIZE 2\n0 0 0\n1 1 1\n";
  auto one=CubeLut::parse(cube); check(static_cast<bool>(one),"1D cube parse");
  if(one) { auto p=one.value.apply({0.25F,0.5F,0.75F}); check(p&&near(p.value.r,0.25F)&&near(p.value.g,0.5F)&&near(p.value.b,0.75F),"1D interpolation"); check(one.value.content_hash==""?false:one.value.content_hash.size()==64,"LUT content hash"); }
  auto bad=CubeLut::parse("LUT_3D_SIZE 2\n0 0 0\n"); check(!bad,"malformed cube rejected");
  auto unsupported=CubeLut::parse("LUT_1D_INPUT_RANGE 0 1\nLUT_1D_SIZE 2\n0 0 0\n1 1 1\n"); check(!unsupported,"unsupported range explicit error");
  std::vector<Vec3> id; for(int b=0;b<2;++b)for(int g=0;g<2;++g)for(int r=0;r<2;++r)id.push_back({float(r),float(g),float(b)});
  const auto p=tetrahedral_sample(id,2,{0.2F,0.4F,0.7F}); check(near(p.r,0.2F)&&near(p.g,0.4F)&&near(p.b,0.7F),"tetrahedral identity");
  std::ostringstream cube3d; cube3d<<"LUT_3D_SIZE 2\nDOMAIN_MIN -1 -1 -1\nDOMAIN_MAX 1 1 1\n";
  for(int b=0;b<2;++b) for(int g=0;g<2;++g) for(int r=0;r<2;++r) cube3d<<r<<' '<<g<<' '<<b<<'\n';
  const auto parsed3d=CubeLut::parse(cube3d.str());
  check(parsed3d&&parsed3d.value.size_3d==2&&parsed3d.value.three_d.size()==8,"3D cube parse and domain declarations");
  if(parsed3d) { const auto mapped=parsed3d.value.apply({-1.0F,0.0F,1.0F}); check(mapped&&near(mapped.value.r,0.0F)&&near(mapped.value.g,0.5F)&&near(mapped.value.b,1.0F),"3D cube domain mapping/interpolation"); }
}
void cpu_and_scope_tests() {
  const GradeNodeParams node{1.0F,1.0F,{0.1F,0.0F,0.0F},1.0F};
  const auto p=process_nodes({0.5F,0.5F,0.5F},std::span<const GradeNodeParams>(&node,1));
  check(p&&near(p.value.r,1.1F)&&near(p.value.g,1.0F),"CPU FP32 grading and open domain");
  const auto baked=bake_3d_lut(std::span<const GradeNodeParams>(&node,1),2);
  check(baked&&baked.value.size()==8&&near(baked.value.back().r,2.1F),"CPU FP32 3D LUT bake");
  check(!bake_3d_lut(std::span<const GradeNodeParams>(&node,1),1),"invalid LUT bake size rejected");
  const Vec3 pixels[]={{0,0,0},{1,1,1},{2,0.5F,-0.1F}}; const auto scope=compute_scopes(pixels);
  check(scope&&scope.value.histogram.size()==256&&scope.value.channel_clips[0]==1&&scope.value.channel_clips[2]==1,"scope histogram/waveform/clips");
  check(!compute_scopes(pixels,{0,0,256,true}),"invalid scope dimensions rejected");
}
void metadata_and_fuzz_tests() {
  const auto main8=parse_hvcc_sps_depth(hvcc_fixture(1,{synthetic_sps(8)}));
  check(main8.found&&!main8.malformed&&main8.configuration_profile_idc==1&&main8.luma_bit_depth==8&&main8.chroma_bit_depth==8,"HEVC Main profile SPS 8-bit depth");
  const auto main10=parse_hvcc_sps_depth(hvcc_fixture(2,{synthetic_sps(10)}));
  check(main10.found&&!main10.malformed&&main10.configuration_profile_idc==2&&main10.luma_bit_depth==10&&main10.chroma_bit_depth==10,"HEVC Main10 SPS 10-bit depth");
  const auto main10eight=parse_hvcc_sps_depth(hvcc_fixture(2,{synthetic_sps(8)}));
  check(main10eight.found&&!main10eight.malformed&&main10eight.configuration_profile_idc==2&&main10eight.luma_bit_depth==8,"HEVC Main10 profile with 8-bit SPS depth");
  const auto noSps=parse_hvcc_sps_depth(hvcc_fixture(2,{}));
  check(!noSps.found&&!noSps.malformed,"HEVC missing SPS remains unknown");
  const auto conflict=parse_hvcc_sps_depth(hvcc_fixture(2,{synthetic_sps(8),synthetic_sps(10)}));
  check(conflict.found&&conflict.conflicting,"HEVC conflicting SPS configurations reported");
  std::vector<std::uint8_t> malformed(23,0); malformed[0]=1; malformed[22]=1;
  check(parse_hvcc_sps_depth(malformed).malformed,"HEVC malformed hvcC rejected");
  auto badSps=hvcc_fixture(2,{synthetic_sps(10)}); badSps.pop_back();
  check(parse_hvcc_sps_depth(badSps).malformed,"HEVC malformed SPS rejected");
  const std::uint8_t fixture[]={0,0,0,19,'c','o','l','r','n','c','l','x',0,9,0,16,0,9,0x80};
  const auto parsed=probe_iso_bmff_color(fixture);
  check(parsed&&parsed.value.has_nclx&&parsed.value.primaries==9&&parsed.value.transfer==16&&parsed.value.full_range,"ISO BMFF nclx fixture");
  std::vector<std::uint8_t> hevcBox(27,0); hevcBox[3]=27; hevcBox[4]='h';hevcBox[5]='v';hevcBox[6]='c';hevcBox[7]='C';hevcBox[8]=1;hevcBox[9]=2;hevcBox[24]=1;hevcBox[25]=2;hevcBox[26]=1;
  const auto hevc=probe_iso_bmff_color(hevcBox); check(hevc&&hevc.value.bit_depth==10&&hevc.value.codec_profile_idc==2&&hevc.value.chroma_format_idc==1,"hvcC Main10 4:2:0 parse");
  std::vector<std::uint8_t> av1Box={0,0,0,12,'a','v','1','C',0x81,0,0x40,0x0c};
  const auto av1=probe_iso_bmff_color(av1Box); check(av1&&av1.value.bit_depth==10&&av1.value.chroma_format_idc==1,"av1C 10-bit 4:2:0 parse");
  std::vector<std::uint8_t> hdrBoxes;
  auto appendBox=[&](const char* name,std::size_t payloadSize) { const std::size_t start=hdrBoxes.size(); const std::uint32_t total=static_cast<std::uint32_t>(8+payloadSize); hdrBoxes.insert(hdrBoxes.end(),{static_cast<std::uint8_t>(total>>24U),static_cast<std::uint8_t>(total>>16U),static_cast<std::uint8_t>(total>>8U),static_cast<std::uint8_t>(total),static_cast<std::uint8_t>(name[0]),static_cast<std::uint8_t>(name[1]),static_cast<std::uint8_t>(name[2]),static_cast<std::uint8_t>(name[3])}); hdrBoxes.resize(start+total,0); };
  appendBox("mdcv",24); appendBox("clli",4); appendBox("dvcC",4);
  const auto hdr=probe_iso_bmff_color(hdrBoxes); check(hdr&&hdr.value.has_mastering_display_metadata&&hdr.value.has_content_light_metadata&&hdr.value.has_dolby_vision_configuration,"HDR10 static metadata and Dolby Vision markers");
  const auto pq=resolve_cicp_transfer(16); check(pq.transfer==TransferFunction::pq_st2084&&pq.confidence==DetectionConfidence::codec_cicp,"CICP PQ exact mapping");
  const auto unknown=resolve_cicp_transfer(999); check(unknown.transfer==TransferFunction::lut_required&&unknown.confidence==DetectionConfidence::unknown,"unknown CICP requires LUT");
  const auto primaries=resolve_cicp_primaries(9); check(primaries.primaries==ColorPrimaries::rec2020,"CICP Rec.2020 primaries");
  const std::uint8_t truncated[]={0,0,0,27,'c','o','l','r','n','c','l','x'};
  check(!probe_iso_bmff_color(truncated),"truncated box rejected");
  const std::string vendor="CaptureGammaEquation=S-Log3 CaptureColorPrimaries=S-Gamut3.Cine";
  std::vector<std::uint8_t> sony={0,0,0,0,'f','r','e','e'}; sony.insert(sony.end(),vendor.begin(),vendor.end());
  const auto n=static_cast<std::uint32_t>(sony.size()); sony[0]=n>>24U; sony[1]=n>>16U; sony[2]=n>>8U; sony[3]=n;
  const auto sonyResult=probe_iso_bmff_color(sony);
  check(sonyResult&&sonyResult.value.log_profile==LogProfile::sony_slog3&&sonyResult.value.has_log_profile,"Sony NRTM log profile detection");
  const std::string lutMarker="00000018freeDJI D-Log M Samsung Log";
  (void)lutMarker;
  std::uint32_t seed=0x6d2b79f5U;
  for(std::size_t n=0;n<512;++n) {
    std::vector<std::uint8_t> bytes(n);
    for(auto& b:bytes) { seed^=seed<<13U; seed^=seed>>17U; seed^=seed<<5U; b=static_cast<std::uint8_t>(seed); }
    (void)probe_iso_bmff_color(bytes);
  }
}
void abi_and_hash_tests() { check(sha256_hex("abc")=="ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad","SHA-256 known vector"); check(sizeof(GradeUniformBlock)==48,"std140 host struct ABI"); }
}
int main() {
  transfer_tests(); matrix_tests(); lut_tests(); cpu_and_scope_tests(); metadata_and_fuzz_tests(); abi_and_hash_tests();
  if(failures) { std::cerr<<failures<<" host test(s) failed\n"; return EXIT_FAILURE; }
  std::cout<<"color_engine host tests: PASS\n"; return EXIT_SUCCESS;
}
