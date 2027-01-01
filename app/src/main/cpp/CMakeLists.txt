# SPDX-FileCopyrightText: 2026 Jime contributors
#
# SPDX-License-Identifier: BSD-3-Clause

cmake_minimum_required(VERSION 3.25)

project(rime_jni VERSION 3.0.0)

# for reproducible build
add_link_options("LINKER:--hash-style=gnu,--build-id=none")

# Jime: librime 1.19.2 上游 + fork 扩展移植（append_input /
# get_input_confirmed_pos / commit_current_selection / syllables /
# layout+punctuation+kind / candidate type / UserDictionary db() 等，
# 见 patches/librime-fork-port-1.19.2.patch）。deps/ 不入库，
# 缺标记时自动 apply；多 ABI 并行 configure 用文件锁防竞态。
file(LOCK "${CMAKE_CURRENT_SOURCE_DIR}/.jime-vendored-patch.lock" GUARD FILE TIMEOUT 180)
set(_jime_api_header "${CMAKE_CURRENT_SOURCE_DIR}/deps/librime/src/rime_api.h")
set(_jime_port_patch "${CMAKE_CURRENT_SOURCE_DIR}/patches/librime-fork-port-1.19.2.patch")
if(EXISTS "${_jime_api_header}" AND EXISTS "${_jime_port_patch}")
  file(READ "${_jime_api_header}" _jime_api_content)
  if(NOT _jime_api_content MATCHES "append_input")
    message(STATUS "Jime: applying vendored librime fork-port patch")
    execute_process(
      COMMAND patch -p1 --forward --silent -i "${_jime_port_patch}"
      WORKING_DIRECTORY "${CMAKE_CURRENT_SOURCE_DIR}/deps/librime"
      RESULT_VARIABLE _jime_patch_result)
    if(NOT _jime_patch_result EQUAL 0)
      message(FATAL_ERROR "Jime: failed to apply librime fork-port patch")
    endif()
  endif()
endif()
unset(_jime_api_header)
unset(_jime_port_patch)
unset(_jime_api_content)
unset(_jime_patch_result)

set(CMAKE_MODULE_PATH "${CMAKE_CURRENT_SOURCE_DIR}/cmake" ${CMAKE_MODULE_PATH})

# general options
option(BUILD_SHARED_LIBS "" OFF)
option(BUILD_TESTING "" OFF)

# boost
set(BOOST_VERSION 1.89.0)
set(BOOST_INCLUDE_LIBRARIES
    algorithm
    crc
    dll
    interprocess
    range
    regex
    scope_exit
    signals2
    utility
    vmd
    uuid)
add_subdirectory(deps/boost EXCLUDE_FROM_ALL)

option(YAML_CPP_BUILD_TOOLS "" OFF)
option(YAML_CPP_BUILD_TESTS "" OFF)
option(YAML_CPP_INSTALL "" OFF)
add_subdirectory(deps/librime/deps/yaml-cpp)

# enable compress for leveldb
option(SNAPPY_BUILD_TESTS "" OFF)
option(SNAPPY_BUILD_BENCHMARKS "" OFF)
option(SNAPPY_INSTALL "" OFF)
add_subdirectory(deps/snappy)

set(HAVE_SNAPPY TRUE)
option(LEVELDB_BUILD_TESTS "" OFF)
option(LEVELDB_BUILD_BENCHMARKS "" OFF)
option(LEVELDB_INSTALL "" OFF)
add_subdirectory(deps/librime/deps/leveldb)

add_subdirectory(deps/librime/deps/marisa-trie)
target_compile_options(
  marisa PRIVATE "-ffile-prefix-map=${CMAKE_CURRENT_SOURCE_DIR}=.")

set(LIBMARISA marisa)
option(USE_SYSTEM_MARISA "" ON)
add_subdirectory(deps/OpenCC)
file(GLOB LIBOPENCC_HEADERS deps/OpenCC/src/*.hpp
     "${CMAKE_BINARY_DIR}/deps/OpenCC/src/opencc_config.h")
file(COPY ${LIBOPENCC_HEADERS} DESTINATION "${CMAKE_BINARY_DIR}/include/opencc")

set(X11Keysym "${CMAKE_SOURCE_DIR}/deps/librime/include")
include_directories("${X11Keysym}")

# 如果你把插件目录也移到了 deps 下，这里需要更新为 deps/xxx
set(RIME_PLUGINS librime-lua librime-octagram librime-predict)

# symlink plugins
foreach(plugin ${RIME_PLUGINS})
  # 搜索源路径改为 deps/
  set(PLUGIN_SOURCE_DIR "${CMAKE_SOURCE_DIR}/deps/${plugin}")
  set(PLUGIN_TARGET_DIR "${CMAKE_SOURCE_DIR}/deps/librime/plugins/${plugin}")

  if(NOT EXISTS "${PLUGIN_TARGET_DIR}")
    file(CREATE_LINK "${PLUGIN_SOURCE_DIR}"
         "${PLUGIN_TARGET_DIR}" COPY_ON_ERROR SYMBOLIC)
  endif()
endforeach()

# librime-lua
# 同样将 deps 路径指向 deps/librime-lua-deps
set(LUA_DEPS_SOURCE "${CMAKE_SOURCE_DIR}/deps/librime-lua-deps")
set(LUA_DEPS_TARGET "${CMAKE_SOURCE_DIR}/deps/librime/plugins/librime-lua/thirdparty")

if(NOT EXISTS "${LUA_DEPS_TARGET}")
  file(CREATE_LINK "${LUA_DEPS_SOURCE}"
       "${LUA_DEPS_TARGET}"
       COPY_ON_ERROR SYMBOLIC)
endif()

option(BUILD_TEST "" OFF)
option(BUILD_STATIC "" ON)

# Jime: lock the vendored librime version (WO38 E1-10/5). The version lives
# only inside the untracked nested checkout deps/librime/CMakeLists.txt
# (set(rime_version ...)) — no Gradle version catalog / build.gradle.kts
# pin exists, and that nested tree is not tracked by the Jime repo.
# Fail configure when the vendored tree drifts from the pinned version,
# so a librime bump is always an explicit change of JIME_RIME_VERSION
# below (plus the two vendored patches above), never a silent checkout.
set(JIME_RIME_VERSION "1.19.2")
file(READ "${CMAKE_CURRENT_SOURCE_DIR}/deps/librime/CMakeLists.txt" _jime_librime_cmake)
string(REGEX MATCH "set\\(rime_version ([0-9]+\\.[0-9]+\\.[0-9]+)\\)" _jime_rime_ver_match "${_jime_librime_cmake}")
if(NOT CMAKE_MATCH_1 STREQUAL JIME_RIME_VERSION)
  message(FATAL_ERROR "Jime: vendored librime version mismatch: expected ${JIME_RIME_VERSION}, found '${CMAKE_MATCH_1}' in deps/librime/CMakeLists.txt — update JIME_RIME_VERSION deliberately or restore the vendored tree")
endif()
add_subdirectory(deps/librime)
# Jime: 关 CachedLevelDb（1.19 新增）。真机 .24.9 同步导出 wanxiang
# 返回 -1、en 正常，嫌疑在缓存层元数据/块读取；关掉回到 1.17 已证
# 路径，用户词正确性优先于缓存收益，待上游修好再开。
target_compile_definitions(rime-static PRIVATE RIME_USER_DICT_CACHE_ENABLED=0)
target_compile_options(
  rime-static PRIVATE "-ffile-prefix-map=${CMAKE_CURRENT_SOURCE_DIR}=." "-Wno-error=deprecated-declarations")

target_compile_options(
  rime-lua-objs PRIVATE "-ffile-prefix-map=${CMAKE_CURRENT_SOURCE_DIR}=.")

target_compile_options(
  rime-octagram-objs PRIVATE "-ffile-prefix-map=${CMAKE_CURRENT_SOURCE_DIR}=.")

target_compile_options(
  rime-predict-objs PRIVATE "-ffile-prefix-map=${CMAKE_CURRENT_SOURCE_DIR}=.")

# T9 会话访问器插件（WO52 1.5，自研）：追踪源码，静态库链进 rime_jni。
# 须在 librime_jni 之前加（后者链接 rime-t9 目标）。
add_subdirectory(librime-t9)

add_subdirectory(librime_jni)

add_subdirectory(libmarisa_jni)

# tinyasr 本地语音引擎桥（预编译静态库，arm64）
add_subdirectory(tinyasr_jni)
