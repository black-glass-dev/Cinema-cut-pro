#include "ffmpeg_color_prober.hpp"
#include "hevc_sps_probe.hpp"
extern "C" {
#include <libavformat/avformat.h>
#include <libavcodec/avcodec.h>
#include <libavutil/pixdesc.h>
}
#include <unistd.h>
#include <cstdio>
namespace cinema::color {
namespace {
Result<FfmpegProbeResult> probe(const char* path, int requested_video_ordinal = 0) noexcept {
  if (requested_video_ordinal < 0) return {{},ColorError::invalid_argument};
  if(!path) return {{},ColorError::invalid_argument};
  AVFormatContext* raw=nullptr;
  if(avformat_open_input(&raw,path,nullptr,nullptr)<0) return {{},ColorError::malformed_input};
  struct Guard { AVFormatContext* p; ~Guard(){ avformat_close_input(&p); } } guard{raw};
  if(avformat_find_stream_info(raw,nullptr)<0) return {{},ColorError::malformed_input};
  int video_ordinal=0;
  for(unsigned i=0;i<raw->nb_streams;++i) {
    const AVCodecParameters* p=raw->streams[i]->codecpar;
    if(p->codec_type!=AVMEDIA_TYPE_VIDEO) continue;
    if(video_ordinal++ != requested_video_ordinal) continue;
    FfmpegProbeResult out{};
    out.stream_index=static_cast<int>(i);
    out.video_ordinal=requested_video_ordinal;
    // AVCodecParameters uses 0 for unavailable precision. A pixel format is evidence only
    // when FFmpeg has resolved it from stream configuration; do not invent a fallback.
    out.raw_sample_depth=p->bits_per_raw_sample;
    if(p->format>=0) {
      const AVPixFmtDescriptor* d=av_pix_fmt_desc_get(static_cast<AVPixelFormat>(p->format));
      const char* pixel_name=av_get_pix_fmt_name(static_cast<AVPixelFormat>(p->format));
      if(pixel_name) out.resolved_pixel_format=pixel_name;
      if(d && d->nb_components>=1) {
        out.descriptor_luma_depth=d->comp[0].depth;
        if(d->nb_components>=3) out.descriptor_chroma_depth=d->comp[1].depth;
        out.luma_bit_depth=out.descriptor_luma_depth;
        out.chroma_bit_depth=out.descriptor_chroma_depth;
        if(d->nb_components==1) out.metadata.chroma_format_idc=0;
        else if(d->log2_chroma_w==0) out.metadata.chroma_format_idc=3;
        else if(d->log2_chroma_h==0) out.metadata.chroma_format_idc=2;
        else if(d->log2_chroma_w==1 && d->log2_chroma_h==1) out.metadata.chroma_format_idc=1;
        out.chroma_subsampling=d->log2_chroma_w==0?(d->log2_chroma_h==0?"4:4:4":"4:2:2"):(d->log2_chroma_h==0?"4:2:2":"4:2:0");
      }
    }
    if(p->codec_id==AV_CODEC_ID_HEVC && p->extradata && p->extradata_size>0) {
      const auto sps=parse_hvcc_sps_depth(std::span<const std::uint8_t>(p->extradata,static_cast<std::size_t>(p->extradata_size)));
      out.sps_luma_depth=sps.luma_bit_depth; out.sps_chroma_depth=sps.chroma_bit_depth;
      out.sps_found=sps.found; out.sps_malformed=sps.malformed; out.sps_conflicting=sps.conflicting;
    }
    out.depth_conflict=out.sps_conflicting ||
      (out.raw_sample_depth>0 && out.descriptor_luma_depth>0 && out.raw_sample_depth!=out.descriptor_luma_depth) ||
      (out.sps_found && out.descriptor_luma_depth>0 && (out.sps_luma_depth!=out.descriptor_luma_depth || out.sps_chroma_depth!=out.descriptor_chroma_depth)) ||
      (out.sps_found && out.raw_sample_depth>0 && (out.sps_luma_depth!=out.raw_sample_depth || out.sps_chroma_depth!=out.raw_sample_depth));
    if(!out.depth_conflict && out.luma_bit_depth>0 && out.luma_bit_depth==out.chroma_bit_depth) out.bit_depth=out.luma_bit_depth;
    if(p->codec_id==AV_CODEC_ID_HEVC && p->profile==AV_PROFILE_HEVC_MAIN) out.metadata.codec_profile_idc=1;
    else if(p->codec_id==AV_CODEC_ID_HEVC && p->profile==AV_PROFILE_HEVC_MAIN_10) out.metadata.codec_profile_idc=2;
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
Result<FfmpegProbeResult> probe_ffmpeg_path(const char* path, int video_ordinal) noexcept { return probe(path,video_ordinal); }
Result<FfmpegProbeResult> probe_ffmpeg_fd(int fd, int video_ordinal) noexcept {
  if(fd<0 || video_ordinal<0) return {{},ColorError::invalid_argument}; const int copy=dup(fd); if(copy<0) return {{},ColorError::invalid_argument};
  char path[64]{}; std::snprintf(path,sizeof(path),"/proc/self/fd/%d",copy); const auto result=probe(path,video_ordinal); close(copy); return result;
}
}
