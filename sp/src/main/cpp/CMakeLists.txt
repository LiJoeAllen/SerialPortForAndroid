cmake_minimum_required(VERSION 3.22.1)

project("sp")

add_library(${CMAKE_PROJECT_NAME} SHARED
        serialport.android/SerialPort.cpp
        serialport.android/SerialPort.h
        sp.cpp)

target_link_libraries(${CMAKE_PROJECT_NAME}
        android
        log)