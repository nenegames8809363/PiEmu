#include "piemu/board.hpp"

#include <cassert>
#include <string>

int main() {
    static_assert(piemu::BoardInfo::cpu_cores == 4);
    static_assert(piemu::BoardInfo::ram_bytes == 1024ULL * 1024ULL * 1024ULL);

    const std::string board = piemu::board_info();
    assert(board.find("Raspberry Pi 3 Model B") != std::string::npos);
    assert(board.find("Broadcom BCM2837") != std::string::npos);
    assert(board.find("ARM Cortex-A53") != std::string::npos);
    assert(board.find("4 cores") != std::string::npos);
    assert(board.find("1 GiB RAM") != std::string::npos);

    const std::string status = piemu::backend_status();
    assert(status.find("not linked") != std::string::npos);
    return 0;
}
