package com.example.model.adjustments.engine

object AdjustmentShaderSource {
    const val VERTEX_SHADER = """#version 300 es
        in vec4 aFramePosition;
        in vec4 aTexCoords;
        out vec2 vTexCoords;
        void main() {
            gl_Position = aFramePosition;
            vTexCoords = aTexCoords.xy;
        }
    """

    const val FRAGMENT_SHADER = """#version 300 es
        #ifdef GL_FRAGMENT_PRECISION_HIGH
        precision highp float;
        #else
        precision mediump float;
        #endif
        precision highp int;
        precision highp sampler2D;
        precision highp sampler3D;
        out vec4 fragColor;
        
        uniform sampler2D texSampler;
        uniform int uGradeEnabled;
        uniform int uColorTransformEnabled;

        in vec2 vTexCoords;
        
        
        // Light
        uniform float uExposure; 
        uniform float uBrightness;
        uniform float uContrast;
        uniform float uHighlights;
        uniform float uShadows;
        uniform float uWhites;
        uniform float uBlacks;
        uniform float uFade;
        
        // Professional Color Wheels
        uniform float uLiftR;
        uniform float uLiftG;
        uniform float uLiftB;
        uniform float uGammaR;
        uniform float uGammaG;
        uniform float uGammaB;
        uniform float uGainR;
        uniform float uGainG;
        uniform float uGainB;
        uniform float uOffsetWheelR;
        uniform float uOffsetWheelG;
        uniform float uOffsetWheelB;
        
        // Skin Tone Protection
        uniform float uSkinToneProtection;
        uniform int uSkinToneShowMask;
        uniform float uSkinToneHueCenter;
        uniform float uSkinToneHueWidth;

        // HSL
        uniform float uHslHue0;
        uniform float uHslHue1;
        uniform float uHslHue2;
        uniform float uHslHue3;
        uniform float uHslHue4;
        uniform float uHslHue5;
        uniform float uHslHue6;
        uniform float uHslHue7;

        uniform float uHslSat0;
        uniform float uHslSat1;
        uniform float uHslSat2;
        uniform float uHslSat3;
        uniform float uHslSat4;
        uniform float uHslSat5;
        uniform float uHslSat6;
        uniform float uHslSat7;

        uniform float uHslLum0;
        uniform float uHslLum1;
        uniform float uHslLum2;
        uniform float uHslLum3;
        uniform float uHslLum4;
        uniform float uHslLum5;
        uniform float uHslLum6;
        uniform float uHslLum7;
        uniform int uHslMathVersion;
        
        float getHslHue(int idx) {
            if (idx == 0) return uHslHue0; if (idx == 1) return uHslHue1; if (idx == 2) return uHslHue2; if (idx == 3) return uHslHue3;
            if (idx == 4) return uHslHue4; if (idx == 5) return uHslHue5; if (idx == 6) return uHslHue6; return uHslHue7;
        }
        float getHslSat(int idx) {
            if (idx == 0) return uHslSat0; if (idx == 1) return uHslSat1; if (idx == 2) return uHslSat2; if (idx == 3) return uHslSat3;
            if (idx == 4) return uHslSat4; if (idx == 5) return uHslSat5; if (idx == 6) return uHslSat6; return uHslSat7;
        }
        float getHslLum(int idx) {
            if (idx == 0) return uHslLum0; if (idx == 1) return uHslLum1; if (idx == 2) return uHslLum2; if (idx == 3) return uHslLum3;
            if (idx == 4) return uHslLum4; if (idx == 5) return uHslLum5; if (idx == 6) return uHslLum6; return uHslLum7;
        }
        
        // LUT
        uniform int uLutEnabled;
        uniform int uLutPlacement; // 0=input/direct space, 1=post-CST display space
        uniform float uLutIntensity;
        uniform float uLutSize;
        uniform sampler3D uLutTexture;

        // Curve texture rows: master-composed RGB; luma and hue curves; saturation curves.
        uniform int uRgbCurvesEnabled;
        uniform int uLumaCurveEnabled;
        uniform int uHueCurvesEnabled;
        uniform int uSaturationCurvesEnabled;
        uniform sampler2D uCurveTexture;
        
        // HSL Qualifier
        uniform int uQualEnabled;
        uniform float uQualHueCenter;
        uniform float uQualHueWidth;
        uniform float uQualHueFeather;
        uniform float uQualSatMin;
        uniform float uQualSatMax;
        uniform float uQualSatFeather;
        uniform float uQualLumMin;
        uniform float uQualLumMax;
        uniform float uQualLumFeather;
        uniform int uQualInvert;
        uniform int uQualShowMatte;
        
        uniform float uQualHueShift;
        uniform float uQualSat;
        uniform float uQualLum;
        uniform float uQualContrast;
        uniform float uQualTemp;
        uniform float uQualTint;

        // Color
        uniform float uSaturation;
        uniform float uVibrance;
        uniform float uTemperature;
        uniform float uTint;
        uniform int uColorMathVersion;
        
        // Effects
        uniform float uVignetteAmount;
        uniform float uVignetteMidpoint;
        uniform float uVignetteFeather;
        uniform float uVignetteRoundness;
        uniform float uGrainAmount;
        uniform float uGrainSize;
        uniform float uGrainRoughness;
        uniform float uTime; 
        
        // RGB
        uniform float uChannelMixerRR;
        uniform float uChannelMixerRG;
        uniform float uChannelMixerRB;
        uniform float uChannelMixerGR;
        uniform float uChannelMixerGG;
        uniform float uChannelMixerGB;
        uniform float uChannelMixerBR;
        uniform float uChannelMixerBG;
        uniform float uChannelMixerBB;
        uniform float uChannelMultiplierR;
        uniform float uChannelMultiplierG;
        uniform float uChannelMultiplierB;
        uniform float uChannelOffsetR;
        uniform float uChannelOffsetG;
        uniform float uChannelOffsetB;
        
        // Color Balance
        uniform float uShadowBalanceR;
        uniform float uShadowBalanceG;
        uniform float uShadowBalanceB;
        uniform float uMidtoneBalanceR;
        uniform float uMidtoneBalanceG;
        uniform float uMidtoneBalanceB;
        uniform float uHighlightBalanceR;
        uniform float uHighlightBalanceG;
        uniform float uHighlightBalanceB;
        uniform float uShadowLumaMin;
        uniform float uShadowLumaMax;
        uniform float uHighlightLumaMin;
        uniform float uHighlightLumaMax;

        // Detail
        uniform float uDehaze;
        uniform float uClarity;
        uniform float uStructure;
        uniform float uSharpness;
        uniform float uResolutionX;
        uniform float uResolutionY;
        
        // Input Color Management
        uniform int uInputLogType; // 0=None, 1=SLog3, 2=CLog, 3=VLog, 4=Rec2020
        uniform int uOutputColorSpace; // 0=Rec709, 1=Rec2020, 2=HLG
        uniform int uToneMappingMode; // 0=None, 1=Simple, 2=Filmic, 3=Highlight Rolloff
        uniform float uHighlightRolloff;
        uniform float uInMat00; uniform float uInMat01; uniform float uInMat02;
        uniform float uInMat10; uniform float uInMat11; uniform float uInMat12;
        uniform float uInMat20; uniform float uInMat21; uniform float uInMat22;
        uniform float uOutMat00; uniform float uOutMat01; uniform float uOutMat02;
        uniform float uOutMat10; uniform float uOutMat11; uniform float uOutMat12;
        uniform float uOutMat20; uniform float uOutMat21; uniform float uOutMat22;
        uniform int uInMatEnabled; uniform int uOutMatEnabled;
        uniform float uLutDomainMinR; uniform float uLutDomainMinG; uniform float uLutDomainMinB;
        uniform float uLutDomainMaxR; uniform float uLutDomainMaxG; uniform float uLutDomainMaxB;
        
        float luminance(vec3 color) {
            return dot(color, vec3(0.2126, 0.7152, 0.0722));
        }

        highp float exp10f(highp float x) { return exp2(x * 3.321928094887362); }
        highp float decBt709(highp float v) { return v < 0.081 ? v / 4.5 : pow(max((v + 0.099) / 1.099, 0.0), 1.0 / 0.45); }
        highp float encBt709(highp float x) { x=max(x,0.0); return x<0.018?4.5*x:1.099*pow(x,0.45)-0.099; }
        highp float decHlg(highp float v) { return v<=0.5?(v*v)/3.0:(exp((v-0.55991073)/0.17883277)+0.28466892)/12.0; }
        highp float encHlg(highp float e) { e=max(e,0.0); return e<=0.0833333333333333?sqrt(3.0*e):0.17883277*log(max(12.0*e-0.28466892,1e-6))+0.55991073; }
        highp float decPq(highp float v) { highp float np=pow(max(v,0.0),1.0/78.84375); return pow(max(np-0.8359375,0.0)/max(18.8515625-18.6875*np,1e-6),1.0/0.1593017578); }
        highp float encPq(highp float y) { highp float ym=pow(max(y,0.0),0.1593017578); return pow(max((0.8359375+18.8515625*ym)/(1.0+18.6875*ym),0.0),78.84375); }
        highp float decSLog3(highp float v) { highp float cv=v*1023.0; return cv<171.2102946929?(cv-95.0)*0.01125/(171.2102946929-95.0):0.19*exp10f((cv-420.0)/261.5)-0.01; }
        highp float decSLog2(highp float v) { highp float u=(v-64.0/1023.0)/(876.0/1023.0); return (u<0.030001222851889?(u-0.030001222851889)/3.53881278538813:219.0*(exp10f((u-0.646596)/0.432699)-0.037584)/155.0)*0.9; }
        highp float decVLog(highp float v) { return v<0.181?(v-0.125)/5.6:exp10f((v-0.598206)/0.241514)-0.00873; }
        highp float decCLog1(highp float v) { highp float ire=(v*1023.0-64.0)/876.0; return (ire<0.0730597?-(exp10f((0.0730597-ire)/0.529136)-1.0)/10.1596:(exp10f((ire-0.0730597)/0.529136)-1.0)/10.1596)*0.9; }
        highp float decCLog2(highp float v) { return (v<0.092864125?-(exp10f((0.092864125-v)/0.24136077)-1.0)/87.099375:(exp10f((v-0.092864125)/0.24136077)-1.0)/87.099375)*0.9; }
        highp float decCLog3(highp float v) { if(v<0.097465473)return -(exp10f((0.12783901-v)/0.36726845)-1.0)/14.98325*0.9; if(v<=0.15277891)return ((v-0.12512219)/1.9754798)*0.9; return (exp10f((v-0.12240537)/0.36726845)-1.0)/14.98325*0.9; }
        highp float decLogC3(highp float v) { return v<0.149657834?(v-0.092809)/5.367655:(exp10f((v-0.385537)/0.247190)-0.052272)/5.555556; }
        highp float decLogC4(highp float v) { return v<0.0?v*0.1135972086-0.0180569961:(exp2(14.0*(v-0.092864125)/0.907135875+6.0)-64.0)/2231.826309068; }
        highp float decAppleLog(highp float v) { return v<=0.0?-0.05641088:(v<0.208555316?sqrt(v/47.28711236)-0.05641088:exp2((v-0.69336945)/0.08550479)-0.00964052); }
        highp float decFLog(highp float v) { return v<0.1005377752?(v-0.092864)/8.735631:(exp10f((v-0.790453)/0.344676)-0.009468)/0.555556; }
        highp float decFLog2(highp float v) { return v<0.100686685370811?(v-0.092864)/8.799461:(exp10f((v-0.384316)/0.245281)-0.064829)/5.555556; }
        highp float decNLog(highp float v) { if(v>452.0/1023.0)return exp((v-619.0/1023.0)/(150.0/1023.0)); highp float t=v/(650.0/1023.0); return t*t*t-0.0075; }
        highp float decDLog(highp float v) { return v<=0.14?(v-0.0929)/6.025:(exp10f((v-0.584555)/0.256663)-0.0108)/0.9892; }
        highp float decLog3G10(highp float v) { return v<0.0?v/15.1927-0.01:(exp10f(v/0.224282)-1.0)/155.975327-0.01; }
        highp float decBmdGen5(highp float v) { return v<0.133883783?(v-0.092465753)/8.283605932:exp((v-0.530013339)/0.086928761)-0.005494072; }
        highp float decDi(highp float v) { return v<=0.02740668?v/10.44426855:exp2(v/0.07329248-7.0)-0.0075; }
        highp float decAcescct(highp float v) { return v<=0.155251142?(v-0.072905534)/10.540237742:exp2(v*17.52-9.72); }
        highp vec3 decodeInput(highp vec3 c) {
          if(uInputLogType==1)return vec3(decSLog3(c.r),decSLog3(c.g),decSLog3(c.b));
          if(uInputLogType==2)return vec3(decCLog1(c.r),decCLog1(c.g),decCLog1(c.b));
          if(uInputLogType==3)return vec3(decVLog(c.r),decVLog(c.g),decVLog(c.b));
          if(uInputLogType==4)return vec3(decBt709(c.r),decBt709(c.g),decBt709(c.b));
          if(uInputLogType==5)return vec3(decSLog2(c.r),decSLog2(c.g),decSLog2(c.b));
          if(uInputLogType==6)return vec3(decCLog2(c.r),decCLog2(c.g),decCLog2(c.b));
          if(uInputLogType==7)return vec3(decCLog3(c.r),decCLog3(c.g),decCLog3(c.b));
          if(uInputLogType==8)return vec3(decLogC3(c.r),decLogC3(c.g),decLogC3(c.b));
          if(uInputLogType==9)return vec3(decNLog(c.r),decNLog(c.g),decNLog(c.b));
          if(uInputLogType==10)return vec3(decDLog(c.r),decDLog(c.g),decDLog(c.b));
          if(uInputLogType==11)return vec3(decBmdGen5(c.r),decBmdGen5(c.g),decBmdGen5(c.b));
          if(uInputLogType==12)return vec3(decHlg(c.r),decHlg(c.g),decHlg(c.b));
          if(uInputLogType==13)return vec3(decPq(c.r),decPq(c.g),decPq(c.b));
          if(uInputLogType==14)return vec3(decAppleLog(c.r),decAppleLog(c.g),decAppleLog(c.b));
          if(uInputLogType==15)return vec3(decLogC4(c.r),decLogC4(c.g),decLogC4(c.b));
          if(uInputLogType==16)return vec3(decFLog(c.r),decFLog(c.g),decFLog(c.b));
          if(uInputLogType==17)return vec3(decFLog2(c.r),decFLog2(c.g),decFLog2(c.b));
          if(uInputLogType==18)return vec3(decLog3G10(c.r),decLog3G10(c.g),decLog3G10(c.b));
          if(uInputLogType==19)return vec3(decDi(c.r),decDi(c.g),decDi(c.b));
          if(uInputLogType==20)return vec3(decAcescct(c.r),decAcescct(c.g),decAcescct(c.b));
          return c;
        }
        highp vec3 encodeOutput(highp vec3 c, int transferId) {
          if(transferId==2)return vec3(encBt709(c.r),encBt709(c.g),encBt709(c.b));
          if(transferId==12)return vec3(encHlg(c.r),encHlg(c.g),encHlg(c.b));
          if(transferId==13)return vec3(encPq(c.r),encPq(c.g),encPq(c.b));
          return c;
        }
        vec3 toneMapFilmic(vec3 color) {
            vec3 x = max(color, vec3(0.0));
            return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
        }

        vec3 toneMapSimple(vec3 color) {
            return color / (1.0 + color);
        }

        vec3 toneMapHighlightRolloff(vec3 color, float rolloff) { // 0 to 1
            float threshold = mix(0.9, 0.5, rolloff);
            float remainingRange = max(1.0 - threshold, 0.00001);
            vec3 mapped = vec3(threshold) + (1.0 - threshold) *
                (1.0 - exp(-(color - vec3(threshold)) / remainingRange));
            return mix(color, mapped, step(vec3(threshold), color));
        }
        
        float smoothstep_val(float edge0, float edge1, float x) {
            float t = clamp((x - edge0) / (edge1 - edge0), 0.0, 1.0);
            return t * t * (3.0 - 2.0 * t);
        }

        float rand(vec2 co){
            return fract(sin(dot(co.xy ,vec2(12.9898,78.233))) * 43758.5453);
        }
        
        // RGB to HSL and Back
        vec3 rgb2hsl(vec3 c) {
            vec4 K = vec4(0.0, -1.0 / 3.0, 2.0 / 3.0, -1.0);
            vec4 p = mix(vec4(c.bg, K.wz), vec4(c.gb, K.xy), step(c.b, c.g));
            vec4 q = mix(vec4(p.xyw, c.r), vec4(c.r, p.yzx), step(p.x, c.r));
            float d = q.x - min(q.w, q.y);
            float e = 1.0e-10;
            return vec3(abs(q.z + (q.w - q.y) / (6.0 * d + e)), d / (q.x + e), q.x);
        }

        vec3 hsl2rgb(vec3 c) {
            // Version 1 is the historical HSV-like mapping retained for serialized projects.
            vec4 K = vec4(1.0, 2.0 / 3.0, 1.0 / 3.0, 3.0);
            vec3 p = abs(fract(c.xxx + K.xyz) * 6.0 - K.www);
            return c.z * mix(K.xxx, clamp(p - K.xxx, 0.0, 1.0), c.y);
        }

        vec3 rgb2trueHsl(vec3 c) {
            float maximum = max(c.r, max(c.g, c.b));
            float minimum = min(c.r, min(c.g, c.b));
            float delta = maximum - minimum;
            float lightness = (maximum + minimum) * 0.5;
            if (delta <= 1.0e-10) return vec3(0.0, 0.0, lightness);
            float saturation = delta / max(1.0e-10, 1.0 - abs(2.0 * lightness - 1.0));
            float hue;
            if (maximum == c.r) hue = mod((c.g - c.b) / delta, 6.0);
            else if (maximum == c.g) hue = (c.b - c.r) / delta + 2.0;
            else hue = (c.r - c.g) / delta + 4.0;
            return vec3(fract(hue / 6.0), saturation, lightness);
        }

        vec3 trueHsl2rgb(vec3 hsl) {
            float h = fract(hsl.x) * 6.0;
            float s = clamp(hsl.y, 0.0, 1.0);
            float l = clamp(hsl.z, 0.0, 1.0);
            float chroma = (1.0 - abs(2.0 * l - 1.0)) * s;
            float x = chroma * (1.0 - abs(mod(h, 2.0) - 1.0));
            vec3 rgb;
            if (h < 1.0) rgb = vec3(chroma, x, 0.0);
            else if (h < 2.0) rgb = vec3(x, chroma, 0.0);
            else if (h < 3.0) rgb = vec3(0.0, chroma, x);
            else if (h < 4.0) rgb = vec3(0.0, x, chroma);
            else if (h < 5.0) rgb = vec3(x, 0.0, chroma);
            else rgb = vec3(chroma, 0.0, x);
            float match = l - chroma * 0.5;
            return rgb + vec3(match);
        }

        vec3 sampleAs3DTexture(vec3 c, float size) {
            vec3 dMin = vec3(uLutDomainMinR, uLutDomainMinG, uLutDomainMinB);
            vec3 dMax = vec3(uLutDomainMaxR, uLutDomainMaxG, uLutDomainMaxB);
            vec3 span = max(dMax - dMin, vec3(1e-6));
            vec3 norm = clamp((c - dMin) / span, 0.0, 1.0);
            vec3 p = norm * (size - 1.0);
            ivec3 i = ivec3(floor(p));
            vec3 f = fract(p);
            ivec3 hi = ivec3(int(size) - 1);
            ivec3 p000 = clamp(i, ivec3(0), hi);
            vec3 c000 = texelFetch(uLutTexture, p000, 0).rgb;
            vec3 c100 = texelFetch(uLutTexture, clamp(p000 + ivec3(1,0,0), ivec3(0), hi), 0).rgb;
            vec3 c010 = texelFetch(uLutTexture, clamp(p000 + ivec3(0,1,0), ivec3(0), hi), 0).rgb;
            vec3 c001 = texelFetch(uLutTexture, clamp(p000 + ivec3(0,0,1), ivec3(0), hi), 0).rgb;
            vec3 c110 = texelFetch(uLutTexture, clamp(p000 + ivec3(1,1,0), ivec3(0), hi), 0).rgb;
            vec3 c101 = texelFetch(uLutTexture, clamp(p000 + ivec3(1,0,1), ivec3(0), hi), 0).rgb;
            vec3 c011 = texelFetch(uLutTexture, clamp(p000 + ivec3(0,1,1), ivec3(0), hi), 0).rgb;
            vec3 c111 = texelFetch(uLutTexture, clamp(p000 + ivec3(1,1,1), ivec3(0), hi), 0).rgb;
            if (f.r >= f.g) {
                if (f.g >= f.b) return c000 + f.r*(c100-c000) + f.g*(c110-c100) + f.b*(c111-c110);
                if (f.r >= f.b) return c000 + f.r*(c100-c000) + f.b*(c101-c100) + f.g*(c111-c101);
                return c000 + f.b*(c001-c000) + f.r*(c101-c001) + f.g*(c111-c101);
            }
            if (f.b >= f.g) return c000 + f.b*(c001-c000) + f.g*(c011-c001) + f.r*(c111-c011);
            if (f.b >= f.r) return c000 + f.g*(c010-c000) + f.b*(c011-c010) + f.r*(c111-c011);
            return c000 + f.g*(c010-c000) + f.r*(c110-c010) + f.b*(c111-c110);
        }

        // Apply Lift Gamma Gain Offset
        vec3 applyColorWheels(vec3 c, vec3 lift, vec3 gamma, vec3 gain, vec3 offset) {
            // Lift: pivot around white (1.0)
            c = c * (vec3(1.0) - lift) + lift;
            // Gamma: Power function
            c = pow(max(c, vec3(0.0)), vec3(1.0) / max(gamma, vec3(0.001)));
            // Gain & Offset
            c = c * gain + offset;
            return c;
        }

        float curveTextureX(float value) {
            return (clamp(value, 0.0, 1.0) * 255.0 + 0.5) / 256.0;
        }

        void main() {
            vec4 color = texture(texSampler, vTexCoords);
            if (uGradeEnabled == 0 && uColorTransformEnabled == 0) {
                fragColor = color;
                return;
            }
            if (uGradeEnabled == 0) {
                // Color management is a separate required stage: a neutral creative grade must
                // not bypass an explicitly selected input decode or output-space conversion.
                vec3 converted = decodeInput(color.rgb);
                if (uInMatEnabled == 1) {
                    converted = vec3(dot(converted,vec3(uInMat00,uInMat01,uInMat02)),dot(converted,vec3(uInMat10,uInMat11,uInMat12)),dot(converted,vec3(uInMat20,uInMat21,uInMat22)));
                }
                if (uOutMatEnabled == 1) {
                    converted = vec3(dot(converted,vec3(uOutMat00,uOutMat01,uOutMat02)),dot(converted,vec3(uOutMat10,uOutMat11,uOutMat12)),dot(converted,vec3(uOutMat20,uOutMat21,uOutMat22)));
                }
                if (uOutputColorSpace == 0) {
                    if (uToneMappingMode == 1) converted = toneMapSimple(converted);
                    else if (uToneMappingMode == 2) converted = toneMapFilmic(converted);
                    else if (uToneMappingMode == 3) converted = toneMapHighlightRolloff(converted,uHighlightRolloff);
                    converted = clamp(converted,0.0,1.0);
                    if (uInputLogType != 0) converted = vec3(encBt709(converted.r),encBt709(converted.g),encBt709(converted.b));
                } else if (uOutputColorSpace == 2) {
                    converted=clamp(vec3(encHlg(converted.r),encHlg(converted.g),encHlg(converted.b)),0.0,1.0);
                } else if (uOutputColorSpace == 3) {
                    converted=clamp(vec3(encPq(converted.r),encPq(converted.g),encPq(converted.b)),0.0,1.0);
                }
                fragColor = vec4(converted, color.a);
                return;
            }
            vec3 rgb = color.rgb;
            
            rgb = decodeInput(rgb);
            if (uInMatEnabled == 1) {
                rgb = vec3(dot(rgb,vec3(uInMat00,uInMat01,uInMat02)),dot(rgb,vec3(uInMat10,uInMat11,uInMat12)),dot(rgb,vec3(uInMat20,uInMat21,uInMat22)));
            }

            // Save original normalized linear/Rec709 color for skin tone protection
            vec3 originalRgb = rgb;

            // White Balance (Temperature / Tint)
            if (uColorMathVersion <= 1) {
                float tempR = uTemperature > 0.0 ? 1.0 + uTemperature * 0.2 : 1.0;
                float tempB = uTemperature < 0.0 ? 1.0 - uTemperature * 0.2 : 1.0;
                float tintG = uTint > 0.0 ? 1.0 + uTint * 0.2 : 1.0;
                float tintR = uTint < 0.0 ? 1.0 - uTint * 0.2 : 1.0;
                rgb *= vec3(tempR * tintR, tintG, tempB);
            } else {
                float t = clamp(uTemperature, -1.0, 1.0);
                float ti = clamp(uTint, -1.0, 1.0);
                vec3 wb = vec3((1.0 + 0.08 * t) * (1.0 - 0.08 * ti),
                               (1.0 + 0.08 * ti),
                               (1.0 - 0.08 * t) * (1.0 - 0.08 * ti));
                float wbLuma = max(dot(wb, vec3(0.2126, 0.7152, 0.0722)), 0.0001);
                rgb *= wb / wbLuma;
            }
            
            // Exposure
            rgb *= uExposure; 
            rgb += vec3(uBrightness * 0.2);
            
            // Contrast
            if (uContrast != 0.0) {
                float factor = max(0.0, 1.0 + uContrast);
                rgb = 0.5 + (rgb - vec3(0.5)) * factor;
            }
            
            // Highlights & Shadows
            float luma = luminance(rgb);
            float shadowMask = 1.0 - smoothstep_val(0.0, 0.4, luma);
            float highlightMask = smoothstep_val(0.6, 1.0, luma);
            rgb += (vec3(uShadows) * shadowMask * 0.5) - (vec3(uHighlights) * highlightMask * 0.5);
            
            // Blacks & Whites
            float blackMask = 1.0 - smoothstep_val(0.0, 0.1, luma);
            float whiteMask = smoothstep_val(0.9, 1.0, luma);
            rgb += (vec3(uBlacks) * blackMask * 0.2) - (vec3(uWhites) * whiteMask * 0.2);
            
            // Fade
            if (uFade > 0.0) {
                float fadeAmount = uFade * 0.2;
                rgb = mix(rgb, vec3(fadeAmount) + rgb * (1.0 - fadeAmount * 2.0), uFade);
            }
            
            // Color Wheels
            rgb = applyColorWheels(rgb, vec3(uLiftR, uLiftG, uLiftB), vec3(uGammaR, uGammaG, uGammaB), vec3(uGainR, uGainG, uGainB), vec3(uOffsetWheelR, uOffsetWheelG, uOffsetWheelB));

            // Match the CPU curve processor: master, per-channel RGB, luma, then hue/saturation.
            if (uRgbCurvesEnabled == 1) {
                vec4 redCurve = texture(uCurveTexture, vec2(curveTextureX(rgb.r), 0.1666667));
                vec4 greenCurve = texture(uCurveTexture, vec2(curveTextureX(rgb.g), 0.1666667));
                vec4 blueCurve = texture(uCurveTexture, vec2(curveTextureX(rgb.b), 0.1666667));
                rgb = vec3(redCurve.g, greenCurve.b, blueCurve.a);
            }

            if (uLumaCurveEnabled == 1) {
                float lumaBeforeCurve = luminance(rgb);
                float lumaAfterCurve = texture(
                    uCurveTexture, vec2(curveTextureX(lumaBeforeCurve), 0.5)
                ).r;
                if (lumaBeforeCurve > 0.001) rgb *= lumaAfterCurve / lumaBeforeCurve;
            }
            // Preserve HDR and scene-referred values through grading; clamp only final SDR output.

            if (uHueCurvesEnabled == 1 || uSaturationCurvesEnabled == 1) {
                vec3 curveHsl = uHslMathVersion >= 2 ? rgb2trueHsl(rgb) : rgb2hsl(rgb);
                float neutralCurveValue = 128.0 / 255.0;
                if (uHueCurvesEnabled == 1) {
                    vec4 hueCurves = texture(uCurveTexture, vec2(curveTextureX(curveHsl.x), 0.5));
                    curveHsl.x = fract(curveHsl.x + (hueCurves.g - neutralCurveValue) * 2.0);
                    vec4 hueSatLumaCurves = texture(uCurveTexture, vec2(curveTextureX(curveHsl.x), 0.5));
                    curveHsl.y += (hueSatLumaCurves.b - neutralCurveValue) * 2.0;
                    curveHsl.z += (hueSatLumaCurves.a - neutralCurveValue) * 2.0;
                }
                if (uSaturationCurvesEnabled == 1) {
                    vec4 satCurve = texture(uCurveTexture, vec2(curveTextureX(curveHsl.y), 0.8333333));
                    vec4 lumaSatCurve = texture(uCurveTexture, vec2(curveTextureX(curveHsl.z), 0.8333333));
                    curveHsl.y += (satCurve.r - neutralCurveValue) * 2.0;
                    curveHsl.y += (lumaSatCurve.g - neutralCurveValue) * 2.0;
                }
                curveHsl.y = clamp(curveHsl.y, 0.0, 1.0);
                curveHsl.z = clamp(curveHsl.z, 0.0, 1.0);
                rgb = uHslMathVersion >= 2 ? trueHsl2rgb(curveHsl) : hsl2rgb(curveHsl);
            }

            // Clarity / Structure
            if (uClarity != 0.0 || uStructure != 0.0) {
                float lumaC = luminance(rgb);
                float midtoneC = 1.0 - abs(lumaC - 0.5) * 2.0;
                rgb += vec3((lumaC - 0.5) * uClarity * midtoneC);
                rgb += vec3((rand(vTexCoords * 100.0) - 0.5) * uStructure * 0.1);
            }
            
            // Dehaze (simple)
            if (uDehaze != 0.0) {
                float dark = min(rgb.r, min(rgb.g, rgb.b));
                rgb -= vec3(dark * uDehaze * 0.5);
            }

            // Saturation
            luma = luminance(rgb);
            if (uSaturation != 1.0) {
                rgb = mix(vec3(luma), rgb, uSaturation);
            }
            
            // Vibrance
            if (uVibrance != 0.0) {
                float mx = max(rgb.r, max(rgb.g, rgb.b));
                float mn = min(rgb.r, min(rgb.g, rgb.b));
                float sat = mx - mn;
                float vibMult = 1.0 + uVibrance * (1.0 - sat);
                rgb = mix(vec3(luma), rgb, max(0.0, vibMult));
            }
            
            // HSL Adjustment
            vec3 hsl = uHslMathVersion >= 2 ? rgb2trueHsl(rgb) : rgb2hsl(rgb);
            // Example of shifting hue depending on band:
            // Hue in 0..1 means 0=R, 0.16=Y, 0.33=G
            // This needs complex smooth stepping across 8 bins to be perfect.
            // Simplified: apply hue shifts if they are non-zero.
            float hShift = 0.0; float sShift = 0.0; float lShift = 0.0;
            // Only add if user set something (avoid heavy loop if possible)
            // (Skipped full precise 8-bin interpolation for perf, basic closest-bin approximation)
            float bin = fract(hsl.x + 0.0625) * 8.0; 
            int idx = int(bin);
            int idxNext = idx == 7 ? 0 : idx + 1;
            float f = fract(bin);
            hShift = mix(getHslHue(idx), getHslHue(idxNext), f);
            sShift = mix(getHslSat(idx), getHslSat(idxNext), f);
            lShift = mix(getHslLum(idx), getHslLum(idxNext), f);

            if (abs(hShift) > 1e-5 || abs(sShift) > 1e-5 || abs(lShift) > 1e-5) {
                hsl.x = fract(hsl.x + hShift);
                hsl.y = clamp(hsl.y + sShift, 0.0, 1.0);
                hsl.z = clamp(hsl.z + lShift, 0.0, 1.0);
                rgb = uHslMathVersion >= 2 ? trueHsl2rgb(hsl) : hsl2rgb(hsl);
            }

            // HSL Qualifier
            if (uQualEnabled == 1 || uQualShowMatte == 1) {
                vec3 qhsl = uHslMathVersion >= 2 ? rgb2trueHsl(rgb) : rgb2hsl(rgb);
                
                // Hue mask
                float hd = abs(qhsl.x - uQualHueCenter);
                if (hd > 0.5) hd = 1.0 - hd;
                float hMask = 1.0 - smoothstep_val(uQualHueWidth, uQualHueWidth + uQualHueFeather, hd * 2.0);
                
                // Sat mask
                float sMask = smoothstep_val(uQualSatMin - uQualSatFeather, uQualSatMin, qhsl.y) *
                              (1.0 - smoothstep_val(uQualSatMax, uQualSatMax + uQualSatFeather, qhsl.y));
                              
                // Lum mask
                float lMask = smoothstep_val(uQualLumMin - uQualLumFeather, uQualLumMin, qhsl.z) *
                              (1.0 - smoothstep_val(uQualLumMax, uQualLumMax + uQualLumFeather, qhsl.z));
                              
                float qMask = hMask * sMask * lMask;
                if (uQualInvert == 1) {
                    qMask = 1.0 - qMask;
                }
                
                if (uQualShowMatte == 1) {
                    rgb = vec3(qMask);
                } else if (uQualEnabled == 1 && qMask > 0.0) {
                    // Apply HSL adjustments inside mask
                    qhsl.x = fract(qhsl.x + uQualHueShift * qMask);
                    qhsl.y = clamp(qhsl.y + (uQualSat - 1.0) * qhsl.y * qMask, 0.0, 1.0);
                    qhsl.z = clamp(qhsl.z + uQualLum * qMask, 0.0, 1.0);
                    rgb = uHslMathVersion >= 2 ? trueHsl2rgb(qhsl) : hsl2rgb(qhsl);
                    
                    // Temp/Tint/Contrast
                    if (uQualTemp != 0.0 || uQualTint != 0.0) {
                        float tempAmount = uQualTemp * qMask;
                        float tintAmount = uQualTint * qMask;
                        float tr = tempAmount > 0.0 ? 1.0 + tempAmount * 0.2 : 1.0;
                        float tb = tempAmount < 0.0 ? 1.0 - tempAmount * 0.2 : 1.0;
                        float tg = tintAmount > 0.0 ? 1.0 + tintAmount * 0.2 : 1.0;
                        float tt = tintAmount < 0.0 ? 1.0 - tintAmount * 0.2 : 1.0;
                        rgb.r *= tr * tt;
                        rgb.g *= tg;
                        rgb.b *= tb;
                    }
                    if (uQualContrast != 0.0) {
                        float c = uQualContrast * qMask;
                        rgb = clamp(((rgb - 0.5) * max(c + 1.0, 0.0)) + 0.5, 0.0, 1.0);
                    }
                }
            }

            // Color Balance
            float sm = smoothstep_val(uShadowLumaMax, uShadowLumaMin, luma);
            float hm = smoothstep_val(uHighlightLumaMin, uHighlightLumaMax, luma);
            float mm = max(0.0, 1.0 - sm - hm);
            rgb += vec3(uShadowBalanceR, uShadowBalanceG, uShadowBalanceB) * sm + vec3(uMidtoneBalanceR, uMidtoneBalanceG, uMidtoneBalanceB) * mm + vec3(uHighlightBalanceR, uHighlightBalanceG, uHighlightBalanceB) * hm;
            
            // RGB Channel Mix & Multipliers
            vec3 mixRgb;
            mixRgb.r = dot(rgb, vec3(uChannelMixerRR, uChannelMixerRG, uChannelMixerRB));
            mixRgb.g = dot(rgb, vec3(uChannelMixerGR, uChannelMixerGG, uChannelMixerGB));
            mixRgb.b = dot(rgb, vec3(uChannelMixerBR, uChannelMixerBG, uChannelMixerBB));
            rgb = mixRgb * vec3(uChannelMultiplierR, uChannelMultiplierG, uChannelMultiplierB) + vec3(uChannelOffsetR, uChannelOffsetG, uChannelOffsetB);
            
            // Apply 3D LUT
            if (uLutEnabled == 1 && uLutPlacement == 0) {
                vec3 lutColor = sampleAs3DTexture(rgb, uLutSize);
                rgb = mix(rgb, lutColor, uLutIntensity);
            }
            
            // Apply Skin Tone Protection (Blending graded result towards original based on skin mask)
            if (uSkinToneProtection > 0.0 || uSkinToneShowMask == 1) {
                vec3 origHsl = rgb2hsl(originalRgb);
                
                // Calculate hue mask centering around uSkinToneHueCenter, handling wrapping
                float hueDist = abs(origHsl.x - uSkinToneHueCenter);
                if (hueDist > 0.5) { hueDist = 1.0 - hueDist; }
                float skinMask = 1.0 - smoothstep_val(uSkinToneHueWidth * 0.5, uSkinToneHueWidth, hueDist);
                
                // Saturation and Luminance constraints to avoid protecting greys/blacks/whites
                skinMask *= smoothstep_val(0.15, 0.25, origHsl.y) * (1.0 - smoothstep_val(0.85, 0.95, origHsl.y)); // moderate sat
                skinMask *= smoothstep_val(0.15, 0.25, origHsl.z) * (1.0 - smoothstep_val(0.85, 0.95, origHsl.z)); // moderate luma
                
                if (uSkinToneShowMask == 1) {
                    rgb = mix(vec3(0.0), vec3(1.0, 0.0, 0.0), skinMask);
                } else if (uSkinToneProtection > 0.0) {
                    // Blend final graded RGB back to the original RGB in the skin regions
                    // We blend using skinMask * uSkinToneProtection. This allows the user to have natural skin while background applies LUT/Color
                    rgb = mix(rgb, originalRgb, skinMask * uSkinToneProtection);
                }
            }
            
            // Vignette
            if (uVignetteAmount != 0.0) {
                vec2 centerPos = (vTexCoords - vec2(0.5)) * 2.0;
                if (uVignetteRoundness != 0.0) {
                    centerPos.x *= 1.0 - uVignetteRoundness * 0.5; // simple aspect ratio stretch
                }
                float dist = length(centerPos);
                float vfactor = smoothstep_val(uVignetteMidpoint, uVignetteMidpoint + uVignetteFeather + 0.001, dist);
                rgb *= (1.0 - uVignetteAmount * vfactor);
            }
            
            // Grain
            if (uGrainAmount > 0.0) {
                vec2 noiseCoord = vTexCoords * (1.0 + uGrainSize * 10.0) + vec2(uTime * 0.1);
                float noise = rand(noiseCoord) - 0.5;
                noise *= (0.5 + uGrainRoughness * 0.5);
                rgb += vec3(noise * uGrainAmount * 0.2);
            }
            
            if (uOutMatEnabled == 1) {
                rgb = vec3(dot(rgb,vec3(uOutMat00,uOutMat01,uOutMat02)),dot(rgb,vec3(uOutMat10,uOutMat11,uOutMat12)),dot(rgb,vec3(uOutMat20,uOutMat21,uOutMat22)));
            }
            if (uOutputColorSpace == 0) {
                if (uToneMappingMode == 1) rgb = toneMapSimple(rgb);
                else if (uToneMappingMode == 2) rgb = toneMapFilmic(rgb);
                else if (uToneMappingMode == 3) rgb = toneMapHighlightRolloff(rgb,uHighlightRolloff);
                rgb = clamp(rgb,0.0,1.0);
                if (uInputLogType != 0) rgb = vec3(encBt709(rgb.r),encBt709(rgb.g),encBt709(rgb.b));
            } else if (uOutputColorSpace == 2) {
                rgb=clamp(vec3(encHlg(rgb.r),encHlg(rgb.g),encHlg(rgb.b)),0.0,1.0);
            } else if (uOutputColorSpace == 3) {
                rgb=clamp(vec3(encPq(rgb.r),encPq(rgb.g),encPq(rgb.b)),0.0,1.0);
            }
            if (uLutEnabled == 1 && uLutPlacement == 1) {
                vec3 lutColor = sampleAs3DTexture(rgb, uLutSize);
                rgb = mix(rgb, lutColor, uLutIntensity);
            }

            // Fuse sharpening into the color pass. The four-tap cross kernel avoids an
            // additional full-frame render target/pass; no texture samples are added at 0.
            if (uSharpness > 0.0) {
                vec2 texel = 1.0 / max(vec2(uResolutionX, uResolutionY), vec2(1.0));
                vec3 neighbors =
                    texture(texSampler, vTexCoords + vec2(-texel.x, 0.0)).rgb +
                    texture(texSampler, vTexCoords + vec2( texel.x, 0.0)).rgb +
                    texture(texSampler, vTexCoords + vec2(0.0, -texel.y)).rgb +
                    texture(texSampler, vTexCoords + vec2(0.0,  texel.y)).rgb;
                rgb += (color.rgb - neighbors * 0.25) * (uSharpness * 3.0);
            }

            fragColor = vec4(uOutputColorSpace == 0 ? clamp(rgb, 0.0, 1.0) : rgb, color.a);
        }
    """
    
    const val SHARPEN_FRAGMENT_SHADER = """#version 300 es
        #ifdef GL_FRAGMENT_PRECISION_HIGH
        precision highp float;
        #else
        precision mediump float;
        #endif
        precision highp int;
        precision highp sampler2D;
        precision highp sampler3D;
        out vec4 fragColor;
        
        uniform sampler2D texSampler;
        in vec2 vTexCoords;

        uniform float uSharpness;
        uniform float uResolutionX;
        uniform float uResolutionY;
        
        void main() {
            vec4 color = texture(texSampler, vTexCoords);
            if (uSharpness <= 0.0) {
                fragColor = color;
                return;
            }
            
            vec2 px = 1.0 / vec2(uResolutionX, uResolutionY);
            
            vec3 blur = vec3(0.0);
            blur += texture(texSampler, vTexCoords + vec2(-px.x, -px.y)).rgb;
            blur += texture(texSampler, vTexCoords + vec2( 0.0, -px.y)).rgb;
            blur += texture(texSampler, vTexCoords + vec2( px.x, -px.y)).rgb;
            blur += texture(texSampler, vTexCoords + vec2(-px.x,  0.0)).rgb;
            blur += color.rgb;
            blur += texture(texSampler, vTexCoords + vec2( px.x,  0.0)).rgb;
            blur += texture(texSampler, vTexCoords + vec2(-px.x,  px.y)).rgb;
            blur += texture(texSampler, vTexCoords + vec2( 0.0,  px.y)).rgb;
            blur += texture(texSampler, vTexCoords + vec2( px.x,  px.y)).rgb;
            blur /= 9.0;
            
            vec3 sharpened = color.rgb + (color.rgb - blur) * (uSharpness * 3.0);
            fragColor = vec4(clamp(sharpened, 0.0, 1.0), color.a);
        }
    """
}
