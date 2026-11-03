cmake_minimum_required(VERSION 3.22.1)
project(vthires_aaudio_probe)

add_library(vthires_aaudio_probe SHARED aaudio_probe.cpp)
find_library(log-lib log)
target_link_libraries(vthires_aaudio_probe aaudio dl ${log-lib})

# Match devices using 16 KiB memory pages.
target_link_options(vthires_aaudio_probe PRIVATE "-Wl,-z,max-page-size=16384")
