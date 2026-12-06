#version 300 es
precision highp float;
precision highp int;

layout(location = 0) in vec2 vTexCoord;
layout(location = 0) out vec4 outColor;
uniform sampler2D uSourceTexture;
layout(std140) uniform GradeUniformBlock {
    vec4 uExposureSaturation;
    vec4 uOffsetOpacity;
    uvec4 uModes;
};

void main() {
    vec4 source = texture(uSourceTexture, clamp(vTexCoord, vec2(0.0), vec2(1.0)));
    float gain = exp2(uExposureSaturation.x);
    vec3 graded = source.rgb * gain + uOffsetOpacity.rgb;
    float luma = dot(graded, vec3(0.2126, 0.7152, 0.0722));
    graded = mix(vec3(luma), graded, uExposureSaturation.y);
    outColor = vec4(mix(source.rgb, graded, clamp(uOffsetOpacity.w, 0.0, 1.0)), source.a);
}
