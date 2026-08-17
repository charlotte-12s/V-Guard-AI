cmake_minimum_required(VERSION 3.22.1)

project(vguard)

set(ncnn_DIR ${CMAKE_SOURCE_DIR}/ncnn-20260113-android-vulkan/${ANDROID_ABI}/lib/cmake/ncnn)
find_package(ncnn REQUIRED)

set(OpenCV_DIR ${CMAKE_SOURCE_DIR}/opencv-mobile-4.13.0-android/sdk/native/jni)
find_package(OpenCV REQUIRED)

add_library(${CMAKE_PROJECT_NAME} SHARED native-lib.cpp)

# OpenCV Mobile 静态库启用了 OpenMP，但当前链接命令未显式带上 OpenMP runtime。
# 用 ndk 自带 clang runtime 定位 libomp.a，并按 ABI 链接，解决 __kmpc_* undefined symbol。
if(NOT DEFINED ANDROID_NDK)
    if(DEFINED CMAKE_ANDROID_NDK)
        set(ANDROID_NDK "${CMAKE_ANDROID_NDK}")
    endif()
endif()

set(_libomp_path "")
if(DEFINED ANDROID_NDK AND EXISTS "${ANDROID_NDK}/toolchains/llvm/prebuilt")
    file(GLOB _llvm_prebuilt_dirs "${ANDROID_NDK}/toolchains/llvm/prebuilt/*")
    list(LENGTH _llvm_prebuilt_dirs _llvm_prebuilt_dirs_len)
    if(_llvm_prebuilt_dirs_len GREATER 0)
        list(SORT _llvm_prebuilt_dirs)
        list(GET _llvm_prebuilt_dirs -1 _llvm_prebuilt_dir)

        # 取最高版本 clang 目录（通常如 .../lib/clang/18）
        file(GLOB _clang_dirs "${_llvm_prebuilt_dir}/lib/clang/*")
        list(LENGTH _clang_dirs _clang_dirs_len)
        if(_clang_dirs_len GREATER 0)
            list(SORT _clang_dirs)
            list(GET _clang_dirs -1 _clang_dir)

            if(ANDROID_ABI STREQUAL "arm64-v8a")
                set(_linux_arch "aarch64")
            elseif(ANDROID_ABI STREQUAL "armeabi-v7a")
                set(_linux_arch "arm")
            elseif(ANDROID_ABI STREQUAL "x86_64")
                set(_linux_arch "x86_64")
            elseif(ANDROID_ABI STREQUAL "x86")
                set(_linux_arch "i386")
            endif()

            if(DEFINED _linux_arch)
                set(_libomp_path "${_clang_dir}/lib/linux/${_linux_arch}/libomp.a")
            endif()
        endif()
    endif()
endif()

message(STATUS "OpenCV: ${OpenCV_VERSION}")
if(_libomp_path STREQUAL "" OR NOT EXISTS "${_libomp_path}")
    message(WARNING "libomp.a not found. OpenMP linking may fail.")
else()
    message(STATUS "Using OpenMP runtime: ${_libomp_path}")
endif()

target_link_libraries(${CMAKE_PROJECT_NAME} PRIVATE
        ncnn
        ${OpenCV_LIBS}
        android
        log
        jnigraphics)

if(NOT _libomp_path STREQUAL "" AND EXISTS "${_libomp_path}")
    target_link_libraries(${CMAKE_PROJECT_NAME} PRIVATE "${_libomp_path}")
endif()
