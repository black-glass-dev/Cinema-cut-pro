#include "ffmpeg_color_prober.hpp"
extern "C" {
#include <libavformat/avformat.h>
#include <libavcodec/avcodec.h>
#include <libavutil/pixdesc.h>
}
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
    // AVCodecParameters uses 0 for unavailable precision. A pixel format is evidence only
    // when FFmpeg has resolved it from stream configuration; do not invent a fallback.
    if(p->bits_per_raw_sample>0) out.luma_bit_depth=p->bits_per_raw_sample;
    if(p->format>=0) {
      const AVPixFmtDescriptor* d=av_pix_fmt_desc_get(static_cast<AVPixelFormat>(p->format));
      if(d && d->nb_components>=1) {
        out.luma_bit_depth=d->comp[0].depth;
        if(d->nb_components>=3) out.chroma_bit_depth=d->comp[1].depth;
        if(d->nb_components==1) out.metadata.chroma_format_idc=0;
        else if(d->log2_chroma_w==0) out.metadata.chroma_format_idc=3;
        else if(d->log2_chroma_h==0) out.metadata.chroma_format_idc=2;
        else if(d->log2_chroma_w==1 && d->log2_chroma_h==1) out.metadata.chroma_format_idc=1;
        out.chroma_subsampling=d->log2_chroma_w==0?(d->log2_chroma_h==0?"4:4:4":"4:2:2"):(d->log2_chroma_h==0?"4:2:2":"4:2:0");
      }
    }
    if(out.luma_bit_depth>0 && out.luma_bit_depth==out.chroma_bit_depth) out.bit_depth=out.luma_bit_depth;
    if(p->codec_id==AV_CODEC_ID_HEVC && p->profile==FF_PROFILE_HEVC_MAIN) out.metadata.codec_profile_idc=1;
    else if(p->codec_id==AV_CODEC_ID_HEVC && p->profile==FF_PROFILE_HEVC_MAIN_10) out.metadata.codec_profile_idc=2;
    out.primaries=p->color_primaries; out.transfer=p->color_trc; out.matrix=p->color_space; out.range=p->color_range;
    out.metadata.bit_depth=static_cast<std::uint8_t>(out.bit_depth); out.metadata.width=static_cast<std::uint32_t>(p->width); out.metadata.height=static_cast<std::uint32_t>(p->height);
    // Do not prefix-scan a container: boxes can occur after arbitrarily large mdat data.
    // Fields only exposed by the custom ISO-BMFF parser remain UNKNOWN in this path. Stream
    // fields above come from libavformat and are available for seekable moov-at-end MP4s.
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
