cmake_minimum_required(VERSION 3.22.1)
project(cscode_jni C)

set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED ON)

set(CSCODE_CORE_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/../../../../../cscode-core")
set(CSCODE_CORE_INCLUDE "${CSCODE_CORE_ROOT}/include")
set(CSCODE_CORE_LIB "${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libcscode_core.so")

# Optional WAMR-2.4.6 source tree fetched in Cloud CI (NOT vendored in git)
if(NOT DEFINED WAMR_ROOT_DIR)
    if(DEFINED ENV{WAMR_ROOT_DIR} AND EXISTS "$ENV{WAMR_ROOT_DIR}/build-scripts/runtime_lib.cmake")
        set(WAMR_ROOT_DIR "$ENV{WAMR_ROOT_DIR}")
    elseif(EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/../../../../../third_party/wamr/build-scripts/runtime_lib.cmake")
        set(WAMR_ROOT_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../../../third_party/wamr")
    endif()
endif()

set(CSCODE_JNI_SOURCES cscode_jni.c cscode_wamr.c)
add_library(cscode_jni SHARED ${CSCODE_JNI_SOURCES})
target_include_directories(cscode_jni PRIVATE "${CSCODE_CORE_INCLUDE}" "${CMAKE_CURRENT_SOURCE_DIR}")
target_compile_options(cscode_jni PRIVATE -O2 -Wall -Wextra)

# Mandatory 16 KiB ELF page alignment for Android 15+/16+ devices
target_link_options(cscode_jni PRIVATE
    "-Wl,-z,max-page-size=16384"
    "-Wl,-z,common-page-size=16384"
    "-Wl,--gc-sections"
)

find_library(log-lib log)
find_library(android-lib android)

if(DEFINED WAMR_ROOT_DIR AND EXISTS "${WAMR_ROOT_DIR}/build-scripts/runtime_lib.cmake")
    message(STATUS "Embedding sandboxed WAMR-2.4.6 classic interpreter from ${WAMR_ROOT_DIR}")
    set(WAMR_BUILD_PLATFORM "android")
    set(WAMR_BUILD_TARGET "AARCH64")
    set(WAMR_BUILD_INTERP 1)
    set(WAMR_BUILD_FAST_INTERP 0)
    set(WAMR_BUILD_AOT 0)
    set(WAMR_BUILD_JIT 0)
    set(WAMR_BUILD_LIBC_BUILTIN 0)
    set(WAMR_BUILD_LIBC_WASI 0)
    set(WAMR_BUILD_SIMD 0)
    set(WAMR_BUILD_MULTI_MODULE 0)
    set(WAMR_BUILD_SHARED_MEMORY 0)
    set(WAMR_BUILD_LIB_PTHREAD 0)
    set(WAMR_BUILD_LIB_WASI_THREADS 0)
    set(WAMR_BUILD_BULK_MEMORY 1)
    set(WAMR_BUILD_REF_TYPES 0)
    set(WAMR_BUILD_INSTRUCTION_METERING 1)
    set(WAMR_DISABLE_HW_BOUND_CHECK 1)
    include("${WAMR_ROOT_DIR}/build-scripts/runtime_lib.cmake")

    add_library(cscode_wamr_static STATIC ${WAMR_RUNTIME_LIB_SOURCE})
    target_compile_options(cscode_wamr_static PRIVATE -O2 -fPIC -ffunction-sections -fdata-sections -Wno-unused-parameter)
    target_include_directories(cscode_wamr_static PUBLIC "${WAMR_ROOT_DIR}/core/iwasm/include")

    target_compile_definitions(cscode_jni PRIVATE CSCODE_HAS_WAMR=1)
    target_include_directories(cscode_jni PRIVATE "${WAMR_ROOT_DIR}/core/iwasm/include")
    target_link_libraries(cscode_jni cscode_wamr_static m dl ${android-lib})
else()
    message(WARNING "WAMR_ROOT_DIR not found; building cscode_wamr.c in unavailable stub mode.")
    target_compile_definitions(cscode_jni PRIVATE CSCODE_HAS_WAMR=0)
endif()

if(EXISTS "${CSCODE_CORE_LIB}")
    message(STATUS "Linking REAL Blood cscode-core: ${CSCODE_CORE_LIB}")
    add_library(cscode_core SHARED IMPORTED)
    set_target_properties(cscode_core PROPERTIES IMPORTED_LOCATION "${CSCODE_CORE_LIB}")
    target_compile_definitions(cscode_jni PRIVATE CSCODE_HAS_BLOOD_CORE=1)
    target_link_libraries(cscode_jni cscode_core ${log-lib})
else()
    message(WARNING "Prebuilt libcscode_core.so not found at ${CSCODE_CORE_LIB}; building JNI shell in stub-link mode.")
    target_compile_definitions(cscode_jni PRIVATE CSCODE_HAS_BLOOD_CORE=0)
    target_link_libraries(cscode_jni ${log-lib})
endif()
