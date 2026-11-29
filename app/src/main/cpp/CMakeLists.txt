cmake_minimum_required(VERSION 3.22.1)

project("pao_native")

add_library(
    pao_native
    SHARED
    native-lib.cpp
)

find_library(
    log-lib
    log
)

target_link_libraries(
    pao_native
    ${log-lib}
)
