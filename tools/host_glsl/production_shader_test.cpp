#include <EGL/egl.h>
#include <algorithm>
#include <array>
#include <EGL/eglext.h>
#include <GLES3/gl3.h>
#include <cmath>
#include <fstream>
#include <iostream>
#include <map>
#include <sstream>
#include <stdexcept>
#include <string>
#include <vector>

static std::vector<std::string> pixelSummaries;
static void require(bool ok, const std::string& message) { if (!ok) throw std::runtime_error(message); }
static std::string readFile(const char* path) { std::ifstream f(path); require(bool(f), std::string("cannot read ")+path); return {std::istreambuf_iterator<char>(f), {}}; }
static GLuint compile(GLenum type, const std::string& src) {
  GLuint s=glCreateShader(type); const char* p=src.c_str(); glShaderSource(s,1,&p,nullptr); glCompileShader(s);
  GLint ok=0; glGetShaderiv(s,GL_COMPILE_STATUS,&ok); if(!ok){ GLint n=0; glGetShaderiv(s,GL_INFO_LOG_LENGTH,&n); std::string log(n,'\0'); glGetShaderInfoLog(s,n,nullptr,log.data()); throw std::runtime_error("GLSL compile failed: "+log); } return s;
}
static GLint loc(GLuint p,const char* n) { GLint l=glGetUniformLocation(p,n); require(l>=0,std::string("required active uniform missing: ")+n); return l; }
static void I(GLuint p,const char*n,int v){glUniform1i(loc(p,n),v);} static void F(GLuint p,const char*n,float v){glUniform1f(loc(p,n),v);}
struct Renderer {
 GLuint program=0, input=0, lut=0, curve=0, out=0, fbo=0, vao=0, positionBuffer=0, texcoordBuffer=0;
 Renderer(const std::string& vs,const std::string& fs) {
  GLuint v=compile(GL_VERTEX_SHADER,vs), f=compile(GL_FRAGMENT_SHADER,fs); program=glCreateProgram(); glAttachShader(program,v); glAttachShader(program,f); glLinkProgram(program);
  GLint ok=0; glGetProgramiv(program,GL_LINK_STATUS,&ok); if(!ok){GLint n=0;glGetProgramiv(program,GL_INFO_LOG_LENGTH,&n);std::string log(n,'\0');glGetProgramInfoLog(program,n,nullptr,log.data());throw std::runtime_error("program link failed: "+log);} glUseProgram(program);
  glGenVertexArrays(1,&vao);glBindVertexArray(vao); glViewport(0,0,1,1);
  const GLfloat positions[]={-1.f,-1.f,0.f,1.f, 3.f,-1.f,0.f,1.f, -1.f,3.f,0.f,1.f};const GLfloat coords[]={.5f,.5f,0.f,0.f, .5f,.5f,0.f,0.f, .5f,.5f,0.f,0.f};
  glGenBuffers(1,&positionBuffer);glBindBuffer(GL_ARRAY_BUFFER,positionBuffer);glBufferData(GL_ARRAY_BUFFER,sizeof(positions),positions,GL_STATIC_DRAW);GLint pos=glGetAttribLocation(program,"aFramePosition");require(pos>=0,"production vertex position attribute is inactive");glEnableVertexAttribArray(pos);glVertexAttribPointer(pos,4,GL_FLOAT,GL_FALSE,0,nullptr);
  glGenBuffers(1,&texcoordBuffer);glBindBuffer(GL_ARRAY_BUFFER,texcoordBuffer);glBufferData(GL_ARRAY_BUFFER,sizeof(coords),coords,GL_STATIC_DRAW);GLint uv=glGetAttribLocation(program,"aTexCoords");require(uv>=0,"production vertex texcoord attribute is inactive");glEnableVertexAttribArray(uv);glVertexAttribPointer(uv,4,GL_FLOAT,GL_FALSE,0,nullptr);
  glGenTextures(1,&input);glActiveTexture(GL_TEXTURE0);glBindTexture(GL_TEXTURE_2D,input);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);
  // Inputs/output use RGBA32F to avoid quantization obscuring shader math.
  float pixel[4]={0,0,0,1};glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA32F,1,1,0,GL_RGBA,GL_FLOAT,pixel);I(program,"texSampler",0);
  glGenTextures(1,&lut);glActiveTexture(GL_TEXTURE1);glBindTexture(GL_TEXTURE_3D,lut);glTexParameteri(GL_TEXTURE_3D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);glTexParameteri(GL_TEXTURE_3D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);
  float cube[32];for(int i=0;i<8;i++){cube[i*4]=.25f;cube[i*4+1]=.5f;cube[i*4+2]=.75f;cube[i*4+3]=1.f;} glTexImage3D(GL_TEXTURE_3D,0,GL_RGBA32F,2,2,2,0,GL_RGBA,GL_FLOAT,cube);I(program,"uLutTexture",1);
  glGenTextures(1,&curve);glActiveTexture(GL_TEXTURE2);glBindTexture(GL_TEXTURE_2D,curve);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);unsigned char px[4]={0,0,0,255};glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,1,1,0,GL_RGBA,GL_UNSIGNED_BYTE,px);I(program,"uCurveTexture",2);
  glGenTextures(1,&out);glBindTexture(GL_TEXTURE_2D,out);glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA32F,1,1,0,GL_RGBA,GL_FLOAT,nullptr);glGenFramebuffers(1,&fbo);glBindFramebuffer(GL_FRAMEBUFFER,fbo);glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,out,0);require(glCheckFramebufferStatus(GL_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE,"RGBA32F framebuffer incomplete");
  I(program,"uInMatEnabled",0);I(program,"uOutMatEnabled",0);for(int r=0;r<3;r++)for(int c=0;c<3;c++){F(program,("uInMat"+std::to_string(r)+std::to_string(c)).c_str(),r==c?1.f:0.f);F(program,("uOutMat"+std::to_string(r)+std::to_string(c)).c_str(),r==c?1.f:0.f);}
 }
 void defaults(float r,float g,float b,float a,bool grade,bool transform,int logType=0){
  glUseProgram(program);glActiveTexture(GL_TEXTURE0);float v[4]={r,g,b,a};glBindTexture(GL_TEXTURE_2D,input);glTexSubImage2D(GL_TEXTURE_2D,0,0,0,1,1,GL_RGBA,GL_FLOAT,v);
  I(program,"uGradeEnabled",grade);I(program,"uColorTransformEnabled",transform);I(program,"uInputLogType",logType);I(program,"uOutputColorSpace",0);I(program,"uToneMappingMode",0);
  const char* ints[]={"uInMatEnabled","uOutMatEnabled","uLutEnabled","uLutPlacement","uRgbCurvesEnabled","uLumaCurveEnabled","uHueCurvesEnabled","uSaturationCurvesEnabled","uQualEnabled","uQualShowMatte","uQualInvert"};for(auto n:ints)I(program,n,0);
  // These values are the neutral values expected by the actual shader; remaining floats default to zero.
  GLint count=0;glGetProgramiv(program,GL_ACTIVE_UNIFORMS,&count);for(GLint i=0;i<count;i++){char name[256];GLsizei len=0;GLint size=0;GLenum type=0;glGetActiveUniform(program,i,sizeof(name),&len,&size,&type,name);std::string n(name);GLint l=glGetUniformLocation(program,n.c_str());if(l<0)continue;if(type==GL_FLOAT){float x=0; if(n=="uExposure"||n=="uSaturation"||n=="uQualSat"||n=="uGammaR"||n=="uGammaG"||n=="uGammaB"||n=="uGainR"||n=="uGainG"||n=="uGainB"||n=="uChannelMultiplierR"||n=="uChannelMultiplierG"||n=="uChannelMultiplierB"||n=="uChannelMixerRR"||n=="uChannelMixerGG"||n=="uChannelMixerBB")x=1; if(n=="uShadowLumaMax")x=.33f;if(n=="uHighlightLumaMin")x=.66f;if(n=="uHighlightLumaMax")x=1;if(n=="uLutSize")x=2;if(n.rfind("uLutDomainMax",0)==0)x=1;if(n=="uResolutionX"||n=="uResolutionY")x=1;glUniform1f(l,x);} else if(type==GL_INT||type==GL_BOOL){bool known=false;for(auto q:ints)if(n==q)known=true;if(!known&&n!="uGradeEnabled"&&n!="uColorTransformEnabled"&&n!="uInputLogType"&&n!="uOutputColorSpace"&&n!="uToneMappingMode")glUniform1i(l,0);}}
  glDrawArrays(GL_TRIANGLES,0,3); GLenum e=glGetError();require(e==GL_NO_ERROR,"glDrawArrays error "+std::to_string(e));
 }
 void setCurveLut(const std::vector<unsigned char>& rgba){require(rgba.size()==256*3*4,"curve LUT must be 256x3 RGBA8");glActiveTexture(GL_TEXTURE2);glBindTexture(GL_TEXTURE_2D,curve);glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,256,3,0,GL_RGBA,GL_UNSIGNED_BYTE,rgba.data());I(program,"uCurveTexture",2);}
 std::vector<float> pixel(){float p[4];glReadPixels(0,0,1,1,GL_RGBA,GL_FLOAT,p);return {p,p+4};}
 void check(const std::string& label,const std::vector<float>& expected,float tol=.001f){auto a=pixel();for(int i=0;i<3;i++)require(std::abs(a[i]-expected[i])<=tol,label+" channel "+std::to_string(i)+" actual="+std::to_string(a[i])+" expected="+std::to_string(expected[i]));std::ostringstream line;line<<label<<" actualRGBA="<<a[0]<<","<<a[1]<<","<<a[2]<<","<<a[3]<<" expectedRGB="<<expected[0]<<","<<expected[1]<<","<<expected[2]<<" tolerance="<<tol;pixelSummaries.push_back(line.str());std::cout<<line.str()<<"\n";}
};
static float slog3(float v){float c=v*1023.f;return c<171.2102946929f?(c-95.f)*.01125f/(171.2102946929f-95.f):.19f*std::pow(10.f,(c-420.f)/261.5f)-.01f;}
static float oetf(float x){x=std::max(x,0.f);return x<.018f?4.5f*x:1.099f*std::pow(x,.45f)-.099f;}
static float eotf(float x){return x<.081f?x/4.5f:std::pow((x+.099f)/1.099f,1.f/.45f);}
struct HslRef{float h,s,l;};
static HslRef rgbToHslReference(float r,float g,float b){float hi=std::max({r,g,b}),lo=std::min({r,g,b}),d=hi-lo,l=(hi+lo)*.5f;if(d<1e-8f)return{0,0,l};float h;if(hi==r)h=std::fmod((g-b)/d,6.f);else if(hi==g)h=(b-r)/d+2.f;else h=(r-g)/d+4.f;if(h<0)h+=6.f;return{h/6.f,d/(1.f-std::abs(2.f*l-1.f)),l};}
static std::array<float,3> hslToRgbReference(HslRef v){float c=(1.f-std::abs(2.f*v.l-1.f))*v.s,h=v.h*6.f,x=c*(1.f-std::abs(std::fmod(h,2.f)-1.f));std::array<float,3> rgb;if(h<1)rgb={c,x,0};else if(h<2)rgb={x,c,0};else if(h<3)rgb={0,c,x};else if(h<4)rgb={0,x,c};else if(h<5)rgb={x,0,c};else rgb={c,0,x};float m=v.l-c*.5f;for(float&cval:rgb)cval+=m;return rgb;}
static std::array<float,3> mul3(const float*m,const std::array<float,3>&v){return {m[0]*v[0]+m[1]*v[1]+m[2]*v[2],m[3]*v[0]+m[4]*v[1]+m[5]*v[2],m[6]*v[0]+m[7]*v[1]+m[8]*v[2]};}
static void setMatrix(GLuint p,const char*prefix,const float*m){for(int r=0;r<3;r++)for(int c=0;c<3;c++)F(p,(std::string("u")+prefix+"Mat"+std::to_string(r)+std::to_string(c)).c_str(),m[r*3+c]);}
int main(int argc,char**argv){try{
 require(argc==3,"usage: production_shader_test vertex.glsl fragment.glsl");
 auto getProc=(PFNEGLGETPLATFORMDISPLAYEXTPROC)eglGetProcAddress("eglGetPlatformDisplayEXT");require(getProc,"eglGetPlatformDisplayEXT unavailable");EGLDisplay d=getProc(EGL_PLATFORM_SURFACELESS_MESA,EGL_DEFAULT_DISPLAY,nullptr);EGLint major,minor;require(d!=EGL_NO_DISPLAY&&eglInitialize(d,&major,&minor),"surfaceless EGL initialize failed");require(eglBindAPI(EGL_OPENGL_ES_API),"eglBindAPI GLES failed");
 EGLint ca[]={EGL_SURFACE_TYPE,EGL_PBUFFER_BIT,EGL_RENDERABLE_TYPE,EGL_OPENGL_ES3_BIT,EGL_NONE};EGLConfig cfg;EGLint n;require(eglChooseConfig(d,ca,&cfg,1,&n)&&n,"no GLES3 EGL config");EGLint pa[]={EGL_WIDTH,1,EGL_HEIGHT,1,EGL_NONE};EGLSurface s=eglCreatePbufferSurface(d,cfg,pa);EGLint xa[]={EGL_CONTEXT_CLIENT_VERSION,3,EGL_NONE};EGLContext c=eglCreateContext(d,cfg,EGL_NO_CONTEXT,xa);require(s!=EGL_NO_SURFACE&&c!=EGL_NO_CONTEXT&&eglMakeCurrent(d,s,s,c),"EGL GLES3 context failed");std::cout<<"EGL "<<major<<"."<<minor<<" GL="<<glGetString(GL_VERSION)<<" renderer="<<glGetString(GL_RENDERER)<<"\n";
 std::string vs=readFile(argv[1]),fs=readFile(argv[2]);Renderer r(vs,fs);
 r.defaults(.31f,.42f,.53f,.67f,false,false);r.check("identity-float",{.31f,.42f,.53f},.0005f);
 r.defaults(.31f,.42f,.53f,.67f,false,true,0);I(r.program,"uInMatEnabled",1);I(r.program,"uOutMatEnabled",1);r.check("enabled-identity-matrices",{.31f,.42f,.53f},.0005f);
 I(r.program,"uOutMatEnabled",0);F(r.program,"uInMat00",0);F(r.program,"uInMat01",1);F(r.program,"uInMat02",0);F(r.program,"uInMat10",1);F(r.program,"uInMat11",0);F(r.program,"uInMat12",0);F(r.program,"uInMat20",0);F(r.program,"uInMat21",0);F(r.program,"uInMat22",1);glDrawArrays(GL_TRIANGLES,0,3);r.check("input-matrix-row-direction",{.42f,.31f,.53f},.0005f);
 bool absentRejected=false;try{loc(r.program,"uDefinitelyMissingUniform");}catch(const std::runtime_error&){absentRejected=true;}require(absentRejected,"missing required uniform was not rejected");std::cout<<"missing-uniform failure-path=REJECTED (no silent identity substitution)\\n";
 for(int code:{24,43,105,180,235}){float x=code/255.f;r.defaults(x,x,x,1,false,true,1);float y=std::min(1.f,oetf(slog3(x)));r.check("slog3-gray-8bit-in="+std::to_string(code),{y,y,y},.006f);}
 // Sony/ASWF OCIO ACES 1.0.3 forward matrix S-Gamut3.Cine -> ACES reference (AP0),
 // followed by the ACES 1.3 AP0 -> linear Rec.709 matrix and BT.709 OETF.
 const float sonyToAp0[9]={.6387886672f,.2723514337f,.0888598992f,-.0039159061f,1.0880732308f,-.0841573249f,-.0299072021f,-.0264325799f,1.0563397820f};
 const float ap0To709[9]={2.52168618674388f,-1.13413098823972f,-.387555198504164f,-.276479914229922f,1.37271908766826f,-.096239173438334f,-.0153780649660342f,-.152975335867399f,1.16835340083343f};
 const std::array<float,3> code{500.f/1023.f,450.f/1023.f,400.f/1023.f};std::array<float,3> linearIn{slog3(code[0]),slog3(code[1]),slog3(code[2])};auto ap0=mul3(sonyToAp0,linearIn);auto linear709=mul3(ap0To709,ap0);std::vector<float> expected709;for(float c:linear709)expected709.push_back(oetf(std::min(1.f,std::max(0.f,c))));
 r.defaults(code[0],code[1],code[2],1,false,true,1);I(r.program,"uInMatEnabled",1);I(r.program,"uOutMatEnabled",1);setMatrix(r.program,"In",sonyToAp0);setMatrix(r.program,"Out",ap0To709);glDrawArrays(GL_TRIANGLES,0,3);r.check("slog3-sgamut3cine-to-aces-ap0-to-bt709",expected709,.001f);
 r.defaults(.8f,.3f,.1f,1,true,false);F(r.program,"uSaturation",0);glDrawArrays(GL_TRIANGLES,0,3);float lum=.2126f*.8f+.7152f*.3f+.0722f*.1f;r.check("creative-saturation-zero",{lum,lum,lum},.001f);
 float x=420.f/1023.f,y=500.f/1023.f,z=590.f/1023.f;r.defaults(x,y,z,1,true,true,1);F(r.program,"uSaturation",0);glDrawArrays(GL_TRIANGLES,0,3);float l=.2126f*slog3(x)+.7152f*slog3(y)+.0722f*slog3(z);float o=oetf(l);r.check("transform-plus-grade",{o,o,o},.001f);
 // Independent fixed expectations for the production shader's ASC-style wheels.
 // Input (0.2,0.5,0.8), Lift=(0.1,0,0), Gamma=(0.5,1,2),
 // Gain=(1.1,1,0.8), Offset=(0.01,0.02,0.03) -> (0.09624,0.52,0.74554175).
 r.defaults(.2f,.5f,.8f,1,true,false);F(r.program,"uLiftR",.1f);F(r.program,"uGammaR",.5f);F(r.program,"uGammaB",2.f);F(r.program,"uGainR",1.1f);F(r.program,"uGainB",.8f);F(r.program,"uOffsetWheelR",.01f);F(r.program,"uOffsetWheelG",.02f);F(r.program,"uOffsetWheelB",.03f);glDrawArrays(GL_TRIANGLES,0,3);r.check("combined-lift-gamma-gain-offset",{.09624f,.52f,.74554175f},.0005f);
 // Neutral reset vector for all four wheels, including gray and chromatic patches.
 r.defaults(.37f,.37f,.37f,1,true,false);glDrawArrays(GL_TRIANGLES,0,3);r.check("neutral-wheel-gray",{.37f,.37f,.37f},.0001f);
 r.defaults(.23f,.51f,.76f,1,true,false);glDrawArrays(GL_TRIANGLES,0,3);r.check("neutral-wheel-color-patch",{.23f,.51f,.76f},.0001f);
 // Independent hue-ring references for the measured screen convention (right=red, bottom=green,
 // left=cyan, top=magenta), using mean-centered 0.35 edge chroma and the production lift equation.
 r.defaults(.5f,.5f,.5f,1,true,false);F(r.program,"uLiftR",.23333333f);F(r.program,"uLiftG",-.11666667f);F(r.program,"uLiftB",-.11666667f);glDrawArrays(GL_TRIANGLES,0,3);r.check("wheel-right-red-patch-response",{.6166667f,.4416667f,.4416667f},.0002f);
 r.defaults(.5f,.5f,.5f,1,true,false);F(r.program,"uLiftR",0.f);F(r.program,"uLiftG",.175f);F(r.program,"uLiftB",-.175f);glDrawArrays(GL_TRIANGLES,0,3);r.check("wheel-bottom-green-patch-response",{.5f,.5875f,.4125f},.0002f);
 r.defaults(.5f,.5f,.5f,1,true,false);F(r.program,"uLiftR",-.23333333f);F(r.program,"uLiftG",.11666667f);F(r.program,"uLiftB",.11666667f);glDrawArrays(GL_TRIANGLES,0,3);r.check("wheel-left-cyan-patch-response",{.3833333f,.5583333f,.5583333f},.0002f);
 r.defaults(.5f,.5f,.5f,1,true,false);F(r.program,"uLiftR",0.f);F(r.program,"uLiftG",-.175f);F(r.program,"uLiftB",.175f);glDrawArrays(GL_TRIANGLES,0,3);r.check("wheel-top-magenta-patch-response",{.5f,.4125f,.5875f},.0002f);
 // The current temperature/tint controls are intentionally simple channel multipliers.
 r.defaults(.5f,.5f,.5f,1,true,false);F(r.program,"uTemperature",.5f);F(r.program,"uTint",.5f);glDrawArrays(GL_TRIANGLES,0,3);r.check("legacy-temperature-tint-half-positive-v1",{.55f,.55f,.5f},.0001f);
 // Version 2 white balance is tested on linear Rec.709 RGB. Independent reference gains use
 // 8% maximum warm/cool and green/magenta axes, combined multiplicatively and Y-normalized.
 r.defaults(.5f,.5f,.5f,1,true,false);I(r.program,"uColorMathVersion",2);glDrawArrays(GL_TRIANGLES,0,3);r.check("wb-v2-neutral-gray-identity",{.5f,.5f,.5f},.0001f);
 r.defaults(.5f,.5f,.5f,1,true,false);I(r.program,"uColorMathVersion",2);F(r.program,"uTemperature",.5f);glDrawArrays(GL_TRIANGLES,0,3);r.check("wb-v2-warm-gray",{.517096f,.497208f,.477319f},.0002f);
 r.defaults(.5f,.5f,.5f,1,true,false);I(r.program,"uColorMathVersion",2);F(r.program,"uTint",.5f);glDrawArrays(GL_TRIANGLES,0,3);r.check("wb-v2-green-tint-gray",{.471876f,.511199f,.471876f},.0002f);
 r.defaults(.5f,.5f,.5f,1,true,false);I(r.program,"uColorMathVersion",2);F(r.program,"uTemperature",.5f);F(r.program,"uTint",.5f);glDrawArrays(GL_TRIANGLES,0,3);r.check("wb-v2-combined-gray",{.488164f,.508504f,.450613f},.0002f);
 r.defaults(.2f,.45f,.8f,1,true,false);I(r.program,"uColorMathVersion",2);F(r.program,"uTemperature",.5f);F(r.program,"uTint",-.5f);glDrawArrays(GL_TRIANGLES,0,3);r.check("wb-v2-warm-magenta-color-patch",{.218809f,.436971f,.807910f},.001f);
 r.defaults(.55f,.32f,.22f,1,true,false);I(r.program,"uColorMathVersion",2);F(r.program,"uTemperature",.5f);F(r.program,"uTint",.5f);glDrawArrays(GL_TRIANGLES,0,3);r.check("wb-v2-combined-skin-tone-linear-rec709-patch",{.536980f,.325443f,.198270f},.001f);
 // Cross-path fixtures: CPU Bitmap input/output is encoded full-range sRGB; the production GPU
 // grade's declared working values are linear Rec.709. Feed the same encoded source patch after
 // sRGB EOTF and compare the shader's linear result against the CPU's encoded golden converted
 // back to linear. These do not assert that an Android decoder supplies either domain.
 r.defaults(.21404114f,.21404114f,.21404114f,1,true,false);I(r.program,"uColorMathVersion",3);glDrawArrays(GL_TRIANGLES,0,3);r.check("cpu-gpu-matched-srgb-neutral-v3",{.21404114f,.21404114f,.21404114f},.0002f);
 r.defaults(.21404114f,.21404114f,.21404114f,1,true,false);I(r.program,"uColorMathVersion",3);F(r.program,"uTemperature",.5f);glDrawArrays(GL_TRIANGLES,0,3);r.check("cpu-gpu-matched-srgb-warm-v3",{.221360f,.212846f,.204332f},.0002f);
 r.defaults(.21404114f,.21404114f,.21404114f,1,true,false);I(r.program,"uColorMathVersion",3);F(r.program,"uTemperature",-.5f);glDrawArrays(GL_TRIANGLES,0,3);r.check("cpu-gpu-matched-srgb-cool-v3",{.206640f,.215250f,.223860f},.0002f);
 r.defaults(.21404114f,.21404114f,.21404114f,1,true,false);I(r.program,"uColorMathVersion",3);F(r.program,"uTint",.5f);glDrawArrays(GL_TRIANGLES,0,3);r.check("cpu-gpu-matched-srgb-green-tint-v3",{.202002f,.218835f,.202002f},.0002f);
 r.defaults(.21404114f,.21404114f,.21404114f,1,true,false);I(r.program,"uColorMathVersion",3);F(r.program,"uTint",-.5f);glDrawArrays(GL_TRIANGLES,0,3);r.check("cpu-gpu-matched-srgb-magenta-tint-v3",{.226502f,.209079f,.226502f},.0002f);
 r.defaults(.21404114f,.21404114f,.21404114f,1,true,false);I(r.program,"uColorMathVersion",3);F(r.program,"uTemperature",.5f);F(r.program,"uTint",.5f);glDrawArrays(GL_TRIANGLES,0,3);r.check("cpu-gpu-matched-srgb-combined-v3",{.208974f,.217682f,.192899f},.0002f);
 r.defaults(.2632734f,.0835351f,.0396819f,1,true,false);I(r.program,"uColorMathVersion",3);F(r.program,"uTemperature",.5f);F(r.program,"uTint",.5f);glDrawArrays(GL_TRIANGLES,0,3);r.check("cpu-gpu-matched-srgb-skin-patch-v3",{.257041f,.084956f,.035762f},.0002f);
 r.defaults(.073239f,.033105f,.010023f,1,true,false);I(r.program,"uColorMathVersion",3);F(r.program,"uTemperature",.5f);F(r.program,"uTint",.5f);F(r.program,"uExposure",2.f);glDrawArrays(GL_TRIANGLES,0,3);r.check("cpu-gpu-matched-srgb-wb-plus-two-x-exposure-v3",{.143010f,.067336f,.018066f},.0002f);
 r.defaults(.2f,.35f,.6f,1,true,false);F(r.program,"uExposure",2.f);glDrawArrays(GL_TRIANGLES,0,3);r.check("exposure-two-times",{.4f,.7f,1.f},.0001f);
 // Contrast about the implemented 0.5 pivot; expected values are calculated from the documented affine mapping.
 r.defaults(.2f,.5f,.8f,1,true,false);F(r.program,"uContrast",.5f);glDrawArrays(GL_TRIANGLES,0,3);r.check("contrast-positive-half",{.05f,.5f,.95f},.0002f);
 r.defaults(.2f,.5f,.8f,1,true,false);F(r.program,"uContrast",-1.f);glDrawArrays(GL_TRIANGLES,0,3);r.check("contrast-lower-bound-collapse-to-pivot",{.5f,.5f,.5f},.0002f);
 // Saturation 0.5 is independently computed from Rec.709 luma and a 50% chroma mix.
 r.defaults(.8f,.3f,.1f,1,true,false);F(r.program,"uSaturation",.5f);glDrawArrays(GL_TRIANGLES,0,3);float satLuma=.2126f*.8f+.7152f*.3f+.0722f*.1f;r.check("saturation-half",{satLuma+(.8f-satLuma)*.5f,satLuma+(.3f-satLuma)*.5f,satLuma+(.1f-satLuma)*.5f},.0002f);
 r.defaults(.8f,.3f,.1f,1,true,false);I(r.program,"uLutEnabled",1);F(r.program,"uLutIntensity",.5f);F(r.program,"uLutSize",2);glDrawArrays(GL_TRIANGLES,0,3);r.check("lut-intensity-half",{.525f,.4f,.425f},.001f);
 // Production curve texture: identity RGB rows and an independent non-identity channel patch.
 std::vector<unsigned char> identityCurve(256*3*4);for(int y=0;y<3;y++)for(int i=0;i<256;i++){auto k=(y*256+i)*4;for(int c=0;c<4;c++)identityCurve[k+c]=static_cast<unsigned char>(i);}
 r.defaults(.23f,.51f,.76f,1,true,false);r.setCurveLut(identityCurve);I(r.program,"uRgbCurvesEnabled",1);glDrawArrays(GL_TRIANGLES,0,3);r.check("rgb-curve-identity-enabled",{.23f,.51f,.76f},.002f);
 std::vector<unsigned char> channelCurve(256*3*4);for(int y=0;y<3;y++)for(int i=0;i<256;i++){auto k=(y*256+i)*4;channelCurve[k]=0;channelCurve[k+1]=64;channelCurve[k+2]=128;channelCurve[k+3]=192;}
 r.defaults(.23f,.51f,.76f,1,true,false);r.setCurveLut(channelCurve);I(r.program,"uRgbCurvesEnabled",1);glDrawArrays(GL_TRIANGLES,0,3);r.check("rgb-curve-channel-boundary-patch",{64.f/255.f,128.f/255.f,192.f/255.f},.002f);
 // HSL qualifier neutral and positive-lightness references use independent standard HSL math.
 auto qref=rgbToHslReference(.4f,.32f,.24f);
 auto qualify=[&](int version,float lum,float saturation){I(r.program,"uQualEnabled",1);I(r.program,"uHslMathVersion",version);F(r.program,"uQualHueCenter",qref.h);F(r.program,"uQualHueWidth",.5f);F(r.program,"uQualHueFeather",.05f);F(r.program,"uQualSatMin",0);F(r.program,"uQualSatMax",1);F(r.program,"uQualSatFeather",.1f);F(r.program,"uQualLumMin",0);F(r.program,"uQualLumMax",1);F(r.program,"uQualLumFeather",.1f);F(r.program,"uQualLum",lum);F(r.program,"uSaturation",saturation);};
 r.defaults(.4f,.32f,.24f,1,true,false);qualify(2,0,1);glDrawArrays(GL_TRIANGLES,0,3);r.check("true-hsl-neutral-qualifier-identity",{.4f,.32f,.24f},.001f);
 r.defaults(.4f,.32f,.24f,1,true,false);qualify(2,.1f,1.1f);glDrawArrays(GL_TRIANGLES,0,3);auto hslPlus=qref;hslPlus.l+=.1f;auto hslRgb=hslToRgbReference(hslPlus);float hslY=.2126f*hslRgb[0]+.7152f*hslRgb[1]+.0722f*hslRgb[2];for(float&v:hslRgb)v=hslY+(v-hslY)*1.1f;r.check("true-hsl-lightness-plus-combined-saturation",{hslRgb[0],hslRgb[1],hslRgb[2]},.002f);
 // Serialized version 1 remains on the historical HSV-like path: +0.2 qualifier value raises HSV value to 1.0 here.
 auto legacyRef=rgbToHslReference(.8f,.4f,.2f);r.defaults(.8f,.4f,.2f,1,true,false);qualify(1,.2f,1);F(r.program,"uQualHueCenter",legacyRef.h);glDrawArrays(GL_TRIANGLES,0,3);r.check("legacy-hsl-version1-frozen-output",{1.f,.5f,.25f},.002f);
 r.defaults(.8f,.3f,.1f,1,true,false);I(r.program,"uLutEnabled",1);F(r.program,"uLutIntensity",1);F(r.program,"uLutSize",2);glDrawArrays(GL_TRIANGLES,0,3);r.check("constant-3d-lut",{.25f,.5f,.75f},.001f);
 r.defaults(.8f,.8f,.8f,1,false,true,4);I(r.program,"uToneMappingMode",1);glDrawArrays(GL_TRIANGLES,0,3);float m=eotf(.8f);m=m/(1+m);float t=oetf(m);r.check("simple-tone-map",{t,t,t},.001f);
 std::cout<<"::notice title=Host GPU complete pixel vector::";for(size_t i=0;i<pixelSummaries.size();i++)std::cout<<(i?" | ":"")<<pixelSummaries[i];std::cout<<"\n";
 std::cout<<"HOST_GPU_ASSERTIONS=PASS (RGBA32F input/output; normalized full-range signal vectors; synthetic and Sony/ACES matrices enabled in dedicated vectors; tolerance <=0.006 for 8-bit S-Log3 samples)\n";eglMakeCurrent(d,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT);eglDestroyContext(d,c);eglDestroySurface(d,s);eglTerminate(d);return 0;
 }catch(const std::exception&e){std::cerr<<"HOST_GPU_ASSERTIONS=FAIL: "<<e.what()<<"\n";return 1;}}
