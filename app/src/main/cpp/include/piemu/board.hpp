#pragma once

#include <cstdint>
#include <string>

namespace piemu {

struct BoardInfo final {
    static constexpr std::uint32_t cpu_cores = 4;
    static constexpr std::uint64_t ram_bytes = 1024ULL * 1024ULL * 1024ULL;
    static constexpr const char* model = "Raspberry Pi 3 Model B";
    static constexpr const char* soc = "Broadcom BCM2837";
    static constexpr const char* cpu = "ARM Cortex-A53";
    static constexpr const char* architecture = "ARMv8-A / AArch64";
};

std::string backend_status();
std::string board_info();

} // namespace piemu
