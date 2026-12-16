cmake_minimum_required(VERSION 3.22.1)
project(PiEmuNative LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

add_library(piemu_core STATIC
    src/board.cpp
)
target_include_directories(piemu_core PUBLIC include)
target_compile_options(piemu_core PRIVATE -Wall -Wextra -Wpedantic)

add_library(piemu SHARED
    src/native-lib.cpp
)
target_include_directories(piemu PRIVATE include)
find_library(log-lib log)
target_link_libraries(piemu PRIVATE piemu_core ${log-lib})
