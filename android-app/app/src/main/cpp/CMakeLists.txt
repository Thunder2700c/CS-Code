cmake_minimum_required(VERSION 3.22.1)
project(cscode_jni C)

set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED ON)

set(CSCODE_CORE_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/../../../../../cscode-core")
set(CSCODE_CORE_INCLUDE "${CSCODE_CORE_ROOT}/include")
set(CSCODE_CORE_LIB "${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libcscode_core.so")

add_library(cscode_jni SHARED cscode_jni.c)
target_include_directories(cscode_jni PRIVATE "${CSCODE_CORE_INCLUDE}")
target_compile_options(cscode_jni PRIVATE -O2 -Wall -Wextra)

# Mandatory 16 KiB ELF page alignment for Android 15+/16+ devices
target_link_options(cscode_jni PRIVATE
    "-Wl,-z,max-page-size=16384"
    "-Wl,-z,common-page-size=16384"
)

find_library(log-lib log)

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
