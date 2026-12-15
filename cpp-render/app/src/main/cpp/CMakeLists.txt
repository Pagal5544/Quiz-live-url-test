cmake_minimum_required(VERSION 3.22.1)
project(cpprender)
add_library(cpprender SHARED renderer.cpp)
target_link_libraries(cpprender GLESv3 log)
