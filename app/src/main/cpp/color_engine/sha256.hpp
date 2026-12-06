#pragma once
#include <array>
#include <cstdint>
#include <string_view>
#include <string>

namespace cinema::color {
[[nodiscard]] std::array<std::uint8_t, 32> sha256(std::string_view bytes) noexcept;
[[nodiscard]] std::string sha256_hex(std::string_view bytes);
}  // namespace cinema::color
