#include "ffmpeg_color_prober.hpp"
#include <libavformat/avformat.h>
#include <libavcodec/avcodec.h>
#include <unistd.h>
#include <cstdio>
namespace cinema::color {
namespace {
Result<FfmpegProbeResult> probe(const char* path) noexcept {
  if(!path) return {{},ColorError::invalid_argument};
  AVFormatContext* raw=nullptr;
  if(avformat_open_input(&raw,path,nullptr,nullptr)<0) return {{},ColorError::malformed_input};
  struct Guard { AVFormatContext* p; ~Guard(){ avformat_close_input(&p); } } guard{raw};
  if(avformat_find_stream_info(raw,nullptr)<0) return {{},ColorError::malformed_input};
  for(unsigned i=0;i<raw->nb_streams;++i) {
    const AVCodecParameters* p=raw->streams[i]->codecpar;
    if(p->codec_type!=AVMEDIA_TYPE_VIDEO) continue;
    FfmpegProbeResult out{};
    out.bit_depth=p->bits_per_raw_sample>0?p->bits_per_raw_sample:8;
    if(p->format>=0) { const AVPixFmtDescriptor* d=av_pix_fmt_desc_get(static_cast<AVPixelFormat>(p->format)); if(d) { out.bit_depth=d->comp[0].depth; out.chroma_subsampling=d->log2_chroma_w==0?(d->log2_chroma_h==0?"4:4:4":"4:2:2"):(d->log2_chroma_h==0?"4:2:2":"4:2:0"); } }
    out.primaries=p->color_primaries; out.transfer=p->color_trc; out.matrix=p->color_space; out.range=p->color_range;
    out.metadata.bit_depth=static_cast<std::uint8_t>(out.bit_depth); out.metadata.width=static_cast<std::uint32_t>(p->width); out.metadata.height=static_cast<std::uint32_t>(p->height);
    out.mastering_display=av_stream_get_side_data(raw->streams[i],AV_PKT_DATA_MASTERING_DISPLAY_METADATA,nullptr)!=nullptr;
    size_t side_size=0; const auto* clli=av_stream_get_side_data(raw->streams[i],AV_PKT_DATA_CONTENT_LIGHT_LEVEL,&side_size);
    if(clli&&side_size>=sizeof(AVContentLightMetadata)) { const auto* m=reinterpret_cast<const AVContentLightMetadata*>(clli); out.max_cll=m->MaxCLL; out.max_fall=m->MaxFALL; out.metadata.has_content_light_metadata=true; }
    out.metadata.has_mastering_display_metadata=out.mastering_display;
    // Inspect a strictly bounded header sample for QuickTime/vendor metadata; never decode packets.
    FILE* sample=std::fopen(path,"rb");
    if(sample) {
      std::vector<std::uint8_t> bytes(1024U*1024U);
      const auto count=std::fread(bytes.data(),1,bytes.size(),sample); std::fclose(sample); bytes.resize(count);
      const auto vendor=probe_iso_bmff_color(bytes);
      if(vendor) { out.metadata.log_profile=vendor.value.log_profile; out.metadata.log_primaries=vendor.value.log_primaries; out.metadata.has_log_profile=vendor.value.has_log_profile; out.metadata.requires_input_lut=vendor.value.requires_input_lut; out.metadata.log_confidence=vendor.value.log_confidence; out.metadata.evidence=vendor.value.evidence; }
    }
    return {out,ColorError::none};
  }
  return {{},ColorError::unsupported_profile};
}
}
Result<FfmpegProbeResult> probe_ffmpeg_path(const char* path) noexcept { return probe(path); }
Result<FfmpegProbeResult> probe_ffmpeg_fd(int fd) noexcept {
  if(fd<0) return {{},ColorError::invalid_argument}; const int copy=dup(fd); if(copy<0) return {{},ColorError::invalid_argument};
  char path[64]{}; std::snprintf(path,sizeof(path),"/proc/self/fd/%d",copy); const auto result=probe(path); close(copy); return result;
}
}
