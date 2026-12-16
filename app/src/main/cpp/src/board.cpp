#include "piemu/board.hpp"

namespace piemu {

std::string backend_status() {
    return "QEMU raspi3b backend is not linked in this beta. "
           "Image import and library management are available; guest boot is not.";
}

std::string board_info() {
    return std::string(BoardInfo::model) + " | " + BoardInfo::soc + " | " +
           BoardInfo::cpu + " | " + BoardInfo::architecture + " | 4 cores | 1 GiB RAM";
}

} // namespace piemu
