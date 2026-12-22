cmake_minimum_required(VERSION 3.22.1)
project(velxrdp LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(PREBUILT_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/prebuilt/${ANDROID_ABI}")

if(NOT EXISTS "${PREBUILT_ROOT}/lib/libfreerdp3.a")
    message(FATAL_ERROR
        "Prebuilt FreeRDP libraries not found for ABI '${ANDROID_ABI}' at ${PREBUILT_ROOT}.\n"
        "Run scripts/build-freerdp-android.sh first (automatically executed in GitHub Actions)."
    )
endif()

# Include directories for OpenSSL, WinPR3, and FreeRDP3
set(FREERDP_INCLUDE_DIRS
    "${PREBUILT_ROOT}/include"
    "${PREBUILT_ROOT}/include/freerdp3"
    "${PREBUILT_ROOT}/include/winpr3"
)

add_library(velxrdp SHARED
    velx_rdp_jni.cpp
)

target_include_directories(velxrdp PRIVATE ${FREERDP_INCLUDE_DIRS})

target_compile_options(velxrdp PRIVATE
    -O3
    -fvisibility=hidden
    -ffunction-sections
    -fdata-sections
    -Wall
    -Wno-unused-parameter
)

target_link_options(velxrdp PRIVATE
    -Wl,--gc-sections
)

# Import static prebuilt archives
add_library(freerdp_client3 STATIC IMPORTED)
set_target_properties(freerdp_client3 PROPERTIES IMPORTED_LOCATION "${PREBUILT_ROOT}/lib/libfreerdp-client3.a")

add_library(freerdp3 STATIC IMPORTED)
set_target_properties(freerdp3 PROPERTIES IMPORTED_LOCATION "${PREBUILT_ROOT}/lib/libfreerdp3.a")

add_library(winpr3 STATIC IMPORTED)
set_target_properties(winpr3 PROPERTIES IMPORTED_LOCATION "${PREBUILT_ROOT}/lib/libwinpr3.a")

add_library(openssl_ssl STATIC IMPORTED)
set_target_properties(openssl_ssl PROPERTIES IMPORTED_LOCATION "${PREBUILT_ROOT}/lib/libssl.a")

add_library(openssl_crypto STATIC IMPORTED)
set_target_properties(openssl_crypto PROPERTIES IMPORTED_LOCATION "${PREBUILT_ROOT}/lib/libcrypto.a")

# Automatically include any additional static archives emitted by FreeRDP/OpenSSL
file(GLOB ALL_PREBUILT_ARCHIVES "${PREBUILT_ROOT}/lib/*.a")
set(EXTRA_PREBUILT_LIBS "")
foreach(archive ${ALL_PREBUILT_ARCHIVES})
    get_filename_component(archive_name "${archive}" NAME)
    if(NOT archive_name STREQUAL "libfreerdp-client3.a"
       AND NOT archive_name STREQUAL "libfreerdp3.a"
       AND NOT archive_name STREQUAL "libwinpr3.a"
       AND NOT archive_name STREQUAL "libssl.a"
       AND NOT archive_name STREQUAL "libcrypto.a")
        list(APPEND EXTRA_PREBUILT_LIBS "${archive}")
    endif()
endforeach()

# Android system libraries (including mediandk for hardware AMediaCodec H.264 decoding)
find_library(ANDROID_LIB android REQUIRED)
find_library(LOG_LIB log REQUIRED)
find_library(MEDIANDK_LIB mediandk REQUIRED)
find_library(Z_LIB z REQUIRED)

target_link_libraries(velxrdp
    PRIVATE
    -Wl,--start-group
    freerdp_client3
    freerdp3
    winpr3
    ${EXTRA_PREBUILT_LIBS}
    openssl_ssl
    openssl_crypto
    -Wl,--end-group
    ${MEDIANDK_LIB}
    ${ANDROID_LIB}
    ${LOG_LIB}
    ${Z_LIB}
    m
    dl
)
