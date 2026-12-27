cmake_minimum_required(VERSION 3.22)
project(frontend C)
add_library(frontend SHARED frontend.c stage.c)
target_include_directories(frontend PRIVATE ../../../../third_party/blastem) # libretro.h
target_compile_options(frontend PRIVATE -O2 -Wall -Wextra -Wno-unused-parameter)
target_link_libraries(frontend android aaudio EGL GLESv3 log dl)
