# tinyasr JNI bridge: links the prebuilt arm64 static library
# (upstream dkaraush/tinyasr @ 39021c5372df3d311c9968583c60331e03ab097b,
# GPL-3.0-or-later; see tinyasr.h). The app ships arm64-v8a only
# (abiFilters in app/build.gradle.kts), matching the prebuilt.
add_library(tinyasr_prebuilt STATIC IMPORTED)
set_target_properties(tinyasr_prebuilt PROPERTIES
  IMPORTED_LOCATION "${CMAKE_CURRENT_SOURCE_DIR}/prebuilt/${ANDROID_ABI}/libtinyasr.a")

add_library(tinyasr_jni SHARED tinyasr_jni.cc)
target_compile_options(tinyasr_jni PRIVATE
  -fvisibility=hidden -ffunction-sections -fdata-sections)
# 16KB page size alignment for the shared library (Android 15+ devices)
target_link_options(tinyasr_jni PRIVATE "-Wl,-z,max-page-size=16384")
target_link_libraries(tinyasr_jni tinyasr_prebuilt m log dl)
