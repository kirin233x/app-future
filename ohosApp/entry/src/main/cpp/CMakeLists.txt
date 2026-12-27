cmake_minimum_required(VERSION 3.5.0)
project(entry)

set(NATIVERENDER_ROOT_PATH ${CMAKE_CURRENT_SOURCE_DIR})
set(CMAKE_CXX_STANDARD 17)

# DevEco 生成的依赖查找文件（ohpm 依赖的 native 库），@kuikly-open/render 的 libkuikly.so 对应目标 render::kuikly（见 Kuikly 鸿蒙接入文档）
if(DEFINED PACKAGE_FIND_FILE)
    include(${PACKAGE_FIND_FILE})
endif()

include_directories(${NATIVERENDER_ROOT_PATH} ${NATIVERENDER_ROOT_PATH}/include)

add_library(entry SHARED napi_init.cpp host_bridge.cpp image_decode.cpp)

# Kotlin 业务产物：shared 模块编出的 libshared.so（./ohosApp/build_shared.sh 拷贝到 entry/libs/arm64-v8a）
add_library(kuikly_shared SHARED IMPORTED)
set_target_properties(kuikly_shared PROPERTIES
    IMPORTED_LOCATION ${NATIVERENDER_ROOT_PATH}/../../../libs/${OHOS_ARCH}/libshared.so)

target_link_libraries(entry PUBLIC libace_napi.z.so libace_ndk.z.so hilog_ndk.z.so kuikly_shared render::kuikly)
