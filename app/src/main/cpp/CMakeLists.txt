cmake_minimum_required(VERSION 3.22.1)
project(impad_native LANGUAGES C)

add_library(impad_native SHARED prop_spoofer.c)
target_compile_options(impad_native PRIVATE -std=c11 -O2 -fvisibility=hidden -Wall -Wextra)
target_link_options(impad_native PRIVATE "-Wl,-z,max-page-size=16384")
target_link_libraries(impad_native log dl)
