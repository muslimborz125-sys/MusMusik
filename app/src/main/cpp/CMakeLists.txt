cmake_minimum_required(VERSION 3.22.1)
project(musikchromaprint LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 14)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

set(CMAKE_C_FLAGS_RELEASE "${CMAKE_C_FLAGS_RELEASE} -Os")
set(CMAKE_CXX_FLAGS_RELEASE "${CMAKE_CXX_FLAGS_RELEASE} -Os")

set(CHROMAPRINT_SRC "${CMAKE_CURRENT_SOURCE_DIR}/chromaprint/src")
set(KISSFFT_SRC "${CHROMAPRINT_SRC}/3rdparty/kissfft")

add_library(musikchromaprint SHARED
        chromaprint_jni.cpp

        # Official Chromaprint 1.6.2 (MIT) native implementation.
        ${CHROMAPRINT_SRC}/chromaprint.cpp
        ${CHROMAPRINT_SRC}/audio_processor.cpp
        ${CHROMAPRINT_SRC}/chroma.cpp
        ${CHROMAPRINT_SRC}/chroma_resampler.cpp
        ${CHROMAPRINT_SRC}/chroma_filter.cpp
        ${CHROMAPRINT_SRC}/spectrum.cpp
        ${CHROMAPRINT_SRC}/fft.cpp
        ${CHROMAPRINT_SRC}/fft_lib_kissfft.cpp
        ${CHROMAPRINT_SRC}/fingerprinter.cpp
        ${CHROMAPRINT_SRC}/image_builder.cpp
        ${CHROMAPRINT_SRC}/simhash.cpp
        ${CHROMAPRINT_SRC}/silence_remover.cpp
        ${CHROMAPRINT_SRC}/fingerprint_calculator.cpp
        ${CHROMAPRINT_SRC}/fingerprint_compressor.cpp
        ${CHROMAPRINT_SRC}/fingerprint_decompressor.cpp
        ${CHROMAPRINT_SRC}/fingerprinter_configuration.cpp
        ${CHROMAPRINT_SRC}/fingerprint_matcher.cpp
        ${CHROMAPRINT_SRC}/utils/base64.cpp

        # Built-in Chromaprint resampler (same av_resample used by fpcalc).
        ${CHROMAPRINT_SRC}/avresample/resample2.c

        # KissFFT backend bundled by Chromaprint.
        ${KISSFFT_SRC}/kiss_fft.c
        ${KISSFFT_SRC}/kiss_fftr.c
)

target_include_directories(musikchromaprint PRIVATE
        ${CHROMAPRINT_SRC}
        ${KISSFFT_SRC}
)

target_compile_definitions(musikchromaprint PRIVATE
        USE_KISSFFT=1
        USE_INTERNAL_AVRESAMPLE=1
        CHROMAPRINT_NODLL=1
        HAVE_ROUND=1
        HAVE_LRINTF=1
)

# Android 15/16 devices can use 16 KB memory pages. Link all LOAD segments
# with 16 KB alignment so the native library loads on both 4 KB and 16 KB
# page-size kernels (arm64-v8a).
target_link_options(musikchromaprint PRIVATE
        "-Wl,-z,max-page-size=16384"
        "-Wl,-z,common-page-size=16384"
)
