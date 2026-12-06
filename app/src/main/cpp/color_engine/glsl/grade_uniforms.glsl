// GLSL ES 3.00 std140 CPU ABI mirror; each member occupies a full 16-byte slot.
layout(std140) uniform GradeUniformBlock {
    vec4 uExposureSaturation;
    vec4 uOffsetOpacity;
    uvec4 uModes;
};
