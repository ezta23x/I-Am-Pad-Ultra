cmake_minimum_required(VERSION 3.22.1)
project(impad_cow LANGUAGES C)

add_library(impad_cow SHARED prop_cow.c)
target_compile_options(impad_cow PRIVATE -std=c11 -O2 -fvisibility=hidden -Wall -Wextra)
target_link_options(impad_cow PRIVATE "-Wl,-z,max-page-size=16384")
target_link_libraries(impad_cow log)
