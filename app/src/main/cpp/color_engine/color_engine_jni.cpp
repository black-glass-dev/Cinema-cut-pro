#include <jni.h>
#include "transfer_functions.hpp"
#include "ffmpeg_color_prober.hpp"
#include "color_matrices.hpp"
#include "lut_engine.hpp"
#include "scopes.hpp"
#include "sha256.hpp"
#include <string>
#include <vector>
#include <algorithm>
#include <cmath>
#include <cstdio>
namespace {
class UtfChars { public: UtfChars(JNIEnv* e,jstring s):env(e),str(s),ptr(s?e->GetStringUTFChars(s,nullptr):nullptr){} ~UtfChars(){if(ptr)env->ReleaseStringUTFChars(str,ptr);} const char* get()const{return ptr;} private:JNIEnv* env;jstring str;const char* ptr;};
jstring json(JNIEnv* e,const cinema::color::FfmpegProbeResult& p){char b[2048];const auto& m=p.metadata;const char* profile=m.has_log_profile?"vendor-log":"";std::snprintf(b,sizeof(b),"{\"evidenceSource\":\"ffmpeg_avstream_codec_parameters\",\"streamIndex\":%d,\"videoOrdinal\":%d,\"bitDepth\":%d,\"lumaBitDepth\":%d,\"chromaBitDepth\":%d,\"rawSampleDepth\":%d,\"descriptorLumaDepth\":%d,\"descriptorChromaDepth\":%d,\"resolvedPixelFormat\":\"%s\",\"spsLumaDepth\":%d,\"spsChromaDepth\":%d,\"spsFound\":%s,\"spsMalformed\":%s,\"spsConflicting\":%s,\"depthConflict\":%s,\"codecProfileIdc\":%u,\"chromaFormatIdc\":%u,\"chromaSubsampling\":\"%s\",\"primaries\":%d,\"transfer\":%d,\"matrix\":%d,\"range\":%d,\"masteringDisplay\":%s,\"maxCll\":%d,\"maxFall\":%d,\"detectedLogProfile\":\"%s\",\"detectionConfidence\":\"%s\",\"detectionEvidence\":\"%s\",\"requiresInputLut\":%s}",p.stream_index,p.video_ordinal,p.bit_depth,p.luma_bit_depth,p.chroma_bit_depth,p.raw_sample_depth,p.descriptor_luma_depth,p.descriptor_chroma_depth,p.resolved_pixel_format.c_str(),p.sps_luma_depth,p.sps_chroma_depth,p.sps_found?"true":"false",p.sps_malformed?"true":"false",p.sps_conflicting?"true":"false",p.depth_conflict?"true":"false",static_cast<unsigned>(p.metadata.codec_profile_idc),static_cast<unsigned>(p.metadata.chroma_format_idc),p.chroma_subsampling.c_str(),p.primaries,p.transfer,p.matrix,p.range,p.mastering_display?"true":"false",p.max_cll,p.max_fall,profile,m.has_log_profile?"exact_container_tag":"unknown",m.evidence.data(),m.requires_input_lut?"true":"false");return e->NewStringUTF(b);}
}
extern "C" JNIEXPORT jstring JNICALL Java_com_example_timeline_media_NativeColorEngine_nativeProbeFile(JNIEnv* e,jobject,jstring s){UtfChars p(e,s);if(!p.get())return nullptr;auto r=cinema::color::probe_ffmpeg_path(p.get());return r?json(e,r.value):nullptr;}
extern "C" JNIEXPORT jstring JNICALL Java_com_example_timeline_media_NativeColorEngine_nativeProbeFd(JNIEnv* e,jobject,jint fd){auto r=cinema::color::probe_ffmpeg_fd(fd);return r?json(e,r.value):nullptr;}
extern "C" JNIEXPORT jstring JNICALL Java_com_example_timeline_media_NativeColorEngine_nativeProbeFdTrack(JNIEnv* e,jobject,jint fd,jint ordinal){auto r=cinema::color::probe_ffmpeg_fd(fd,ordinal);return r?json(e,r.value):nullptr;}
extern "C" JNIEXPORT jfloatArray JNICALL Java_com_example_timeline_media_NativeColorEngine_nativeComputeColorMatrix(JNIEnv* e,jobject,jint a,jint b){auto r=cinema::color::primaries_to_primaries(static_cast<cinema::color::ColorPrimaries>(a),static_cast<cinema::color::ColorPrimaries>(b));if(!r)return nullptr;auto out=e->NewFloatArray(9);e->SetFloatArrayRegion(out,0,9,r.value.v.data());return out;}
extern "C" JNIEXPORT jbyteArray JNICALL Java_com_example_timeline_media_NativeColorEngine_nativeParseCubeLut(JNIEnv* e,jobject,jstring path){UtfChars p(e,path);if(!p.get())return nullptr;FILE* f=std::fopen(p.get(),"rb");if(!f)return nullptr;std::string text;char buf[4096];while(text.size()<16U*1024U*1024U){auto n=std::fread(buf,1,sizeof(buf),f);text.append(buf,n);if(n<sizeof(buf))break;}std::fclose(f);auto lut=cinema::color::CubeLut::parse(text);if(!lut)return nullptr;const auto bytes=cinema::color::sha256_hex(text);auto out=e->NewByteArray(static_cast<jsize>(bytes.size()));e->SetByteArrayRegion(out,0,static_cast<jsize>(bytes.size()),reinterpret_cast<const jbyte*>(bytes.data()));return out;}
extern "C" JNIEXPORT jfloatArray JNICALL Java_com_example_timeline_media_NativeColorEngine_nativeBakeCubeLut3d(JNIEnv* e,jobject,jbyteArray input,jint size){if(!input||size<2||size>128)return nullptr;const auto n=e->GetArrayLength(input);std::string text(static_cast<std::size_t>(n),'\0');e->GetByteArrayRegion(input,0,n,reinterpret_cast<jbyte*>(text.data()));auto lut=cinema::color::CubeLut::parse(text);if(!lut)return nullptr;std::vector<float> values;values.reserve(static_cast<size_t>(size)*size*size*3);for(int z=0;z<size;++z)for(int y=0;y<size;++y)for(int x=0;x<size;++x){auto c=lut.value.apply({float(x)/(size-1),float(y)/(size-1),float(z)/(size-1)});if(!c)return nullptr;values.insert(values.end(),{c.value.r,c.value.g,c.value.b});}auto out=e->NewFloatArray(static_cast<jsize>(values.size()));e->SetFloatArrayRegion(out,0,static_cast<jsize>(values.size()),values.data());return out;}
extern "C" JNIEXPORT jfloatArray JNICALL Java_com_example_timeline_media_NativeColorEngine_nativeAnalyzeScopes(JNIEnv* e,jobject,jfloatArray rgba,jint w,jint h){if(!rgba||w<=0||h<=0||static_cast<long long>(w)*h>16000000)return nullptr;const jsize n=e->GetArrayLength(rgba);if(n!=w*h*4)return nullptr;std::vector<float> src(static_cast<size_t>(n));e->GetFloatArrayRegion(rgba,0,n,src.data());std::vector<cinema::color::Vec3> pixels;pixels.reserve(static_cast<size_t>(w)*h);for(int i=0;i<w*h;++i)pixels.push_back({src[i*4],src[i*4+1],src[i*4+2]});auto scopes=cinema::color::compute_scopes(pixels);if(!scopes)return nullptr;std::vector<float> out;out.reserve(scopes.value.histogram.size());for(auto v:scopes.value.histogram)out.push_back(static_cast<float>(v));auto a=e->NewFloatArray(static_cast<jsize>(out.size()));e->SetFloatArrayRegion(a,0,static_cast<jsize>(out.size()),out.data());return a;}
extern "C" JNIEXPORT jfloatArray JNICALL Java_com_example_timeline_media_NativeColorEngine_nativeBakeGradeLut3d(
    JNIEnv* e, jobject, jint size, jint input_transfer, jint src_primaries, jint dst_primaries,
    jint output_transfer, jfloat exposure_gain, jfloat brightness, jfloat contrast,
    jint tone_mapping_mode, jfloat highlight_rolloff) {
  using namespace cinema::color;
  if (size < 2 || size > 65 || !std::isfinite(exposure_gain) || !std::isfinite(brightness) ||
      !std::isfinite(contrast) || !std::isfinite(highlight_rolloff) ||
      input_transfer < 0 || input_transfer > static_cast<jint>(TransferFunction::lut_required) ||
      output_transfer < 0 || output_transfer > static_cast<jint>(TransferFunction::lut_required) ||
      src_primaries < 0 || src_primaries > static_cast<jint>(ColorPrimaries::davinci_wide_gamut) ||
      dst_primaries < 0 || dst_primaries > static_cast<jint>(ColorPrimaries::davinci_wide_gamut) ||
      tone_mapping_mode < 0 || tone_mapping_mode > 3) return nullptr;
  const auto matrix = primaries_to_primaries(static_cast<ColorPrimaries>(src_primaries), static_cast<ColorPrimaries>(dst_primaries));
  if (!matrix) return nullptr;
  const auto input = static_cast<TransferFunction>(input_transfer);
  const auto output = static_cast<TransferFunction>(output_transfer);
  const std::size_t count = static_cast<std::size_t>(size) * size * size * 3;
  std::vector<float> values; values.reserve(count);
  const float contrast_factor = (1.0F + contrast) / std::max(1.0F - contrast, 0.01F);
  for (int b = 0; b < size; ++b) for (int g = 0; g < size; ++g) for (int r = 0; r < size; ++r) {
    Vec3 v{static_cast<float>(r) / (size - 1), static_cast<float>(g) / (size - 1), static_cast<float>(b) / (size - 1)};
    auto dr=decode(input,v.r), dg=decode(input,v.g), db=decode(input,v.b);
    if (!dr || !dg || !db) return nullptr;
    v=matrix.value.apply({dr.value,dg.value,db.value});
    v={((v.r*exposure_gain+brightness-0.5F)*contrast_factor)+0.5F,
       ((v.g*exposure_gain+brightness-0.5F)*contrast_factor)+0.5F,
       ((v.b*exposure_gain+brightness-0.5F)*contrast_factor)+0.5F};
    auto tone=[&](float x) {
      if (tone_mapping_mode==1) return x/(1.0F+x);
      if (tone_mapping_mode==2) { const float y=std::max(0.0F,x-0.004F); return (y*(6.2F*y+0.5F))/(y*(6.2F*y+1.7F)+0.06F); }
      if (tone_mapping_mode==3) { const float threshold=0.9F*(1.0F-highlight_rolloff)+0.5F*highlight_rolloff; return x>threshold?threshold+(1.0F-threshold)*(1.0F-std::exp(-(x-threshold)/std::max(1.0F-threshold,1e-5F))):x; }
      return x;
    };
    v={tone(v.r),tone(v.g),tone(v.b)};
    auto er=encode(output,v.r), eg=encode(output,v.g), eb=encode(output,v.b);
    if (!er || !eg || !eb) return nullptr;
    values.insert(values.end(),{er.value,eg.value,eb.value});
  }
  auto result=e->NewFloatArray(static_cast<jsize>(values.size()));
  if (result) e->SetFloatArrayRegion(result,0,static_cast<jsize>(values.size()),values.data());
  return result;
}
