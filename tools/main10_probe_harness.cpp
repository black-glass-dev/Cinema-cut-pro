#include "ffmpeg_color_prober.hpp"
#include <cstdio>
#include <string>

int main(int argc, char** argv) {
  if (argc != 2) return 64;
  const auto result = cinema::color::probe_ffmpeg_path(argv[1]);
  if (!result) {
    std::printf("{\"ok\":false,\"error\":%u}\n", static_cast<unsigned>(result.error));
    return 0;
  }
  const auto& p = result.value;
  std::printf("{\"ok\":true,\"profileIdc\":%u,\"lumaBitDepth\":%d,\"chromaBitDepth\":%d,\"rawSampleDepth\":%d,\"descriptorLumaDepth\":%d,\"descriptorChromaDepth\":%d,\"pixelFormat\":\"%s\",\"spsFound\":%s,\"spsMalformed\":%s,\"spsConflict\":%s,\"spsLumaDepth\":%d,\"spsChromaDepth\":%d,\"depthConflict\":%s,\"chromaFormatIdc\":%u,\"width\":%u,\"height\":%u,\"primaries\":%d,\"transfer\":%d,\"matrix\":%d}\n",
      static_cast<unsigned>(p.metadata.codec_profile_idc), p.luma_bit_depth,
      p.chroma_bit_depth,p.raw_sample_depth,p.descriptor_luma_depth,p.descriptor_chroma_depth,p.resolved_pixel_format.c_str(),p.sps_found?"true":"false",p.sps_malformed?"true":"false",p.sps_conflicting?"true":"false",p.sps_luma_depth,p.sps_chroma_depth,p.depth_conflict?"true":"false",static_cast<unsigned>(p.metadata.chroma_format_idc),
      p.metadata.width, p.metadata.height, p.primaries, p.transfer, p.matrix);
}
