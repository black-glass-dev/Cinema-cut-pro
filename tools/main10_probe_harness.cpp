#include "ffmpeg_color_prober.hpp"
#include "media_color_prober.hpp"
#include <cstdio>
#include <fstream>
#include <iterator>
#include <vector>
#include <string>

int main(int argc, char** argv) {
  if (argc < 2 || argc > 3) return 64;
  const int ordinal = argc == 3 ? std::stoi(argv[2]) : 0;
  const auto result = cinema::color::probe_ffmpeg_path(argv[1], ordinal);
  if (!result) {
    std::printf("{\"ok\":false,\"error\":%u}\n", static_cast<unsigned>(result.error));
    return 0;
  }
  std::ifstream input(argv[1], std::ios::binary);
  std::vector<std::uint8_t> bytes((std::istreambuf_iterator<char>(input)), {});
  const auto container = cinema::color::probe_iso_bmff_color(bytes);
  const auto& p = result.value;
  const bool hasContainer = container && container.value.has_nclx;
  std::printf("{\"ok\":true,\"streamIndex\":%d,\"videoOrdinal\":%d,\"profileIdc\":%u,\"lumaBitDepth\":%d,\"chromaBitDepth\":%d,\"rawSampleDepth\":%d,\"descriptorLumaDepth\":%d,\"descriptorChromaDepth\":%d,\"pixelFormat\":\"%s\",\"spsFound\":%s,\"spsMalformed\":%s,\"spsConflict\":%s,\"spsLumaDepth\":%d,\"spsChromaDepth\":%d,\"depthConflict\":%s,\"chromaFormatIdc\":%u,\"width\":%u,\"height\":%u,\"primaries\":%d,\"transfer\":%d,\"matrix\":%d,\"range\":%d,\"containerHasNclx\":%s,\"containerPrimaries\":%u,\"containerTransfer\":%u,\"containerMatrix\":%u,\"containerFullRange\":%s}\n",
      p.stream_index,p.video_ordinal,static_cast<unsigned>(p.metadata.codec_profile_idc), p.luma_bit_depth,
      p.chroma_bit_depth,p.raw_sample_depth,p.descriptor_luma_depth,p.descriptor_chroma_depth,p.resolved_pixel_format.c_str(),p.sps_found?"true":"false",p.sps_malformed?"true":"false",p.sps_conflicting?"true":"false",p.sps_luma_depth,p.sps_chroma_depth,p.depth_conflict?"true":"false",static_cast<unsigned>(p.metadata.chroma_format_idc),
      p.metadata.width, p.metadata.height, p.primaries, p.transfer, p.matrix, p.range,
      hasContainer?"true":"false", hasContainer?container.value.primaries:0,
      hasContainer?container.value.transfer:0, hasContainer?container.value.matrix:0,
      hasContainer&&container.value.full_range?"true":"false");
}
