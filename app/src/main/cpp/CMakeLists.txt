# Native code for MP3 export: the LAME encoder (LGPL, its own shared library so it stays replaceable)
# and a small JNI bridge.
cmake_minimum_required(VERSION 3.22.1)
project(voicestudio_mp3 C)

file(GLOB LAME_SOURCES ${CMAKE_CURRENT_SOURCE_DIR}/lame/libmp3lame/*.c)
add_library(mp3lame SHARED ${LAME_SOURCES})
target_compile_definitions(mp3lame PRIVATE HAVE_CONFIG_H)
target_include_directories(mp3lame PRIVATE lame lame/include lame/libmp3lame)
target_compile_options(mp3lame PRIVATE -O2 -w -fvisibility=default)
target_link_libraries(mp3lame m)
target_link_options(mp3lame PRIVATE "-Wl,-z,max-page-size=16384")

add_library(vsmp3 SHARED mp3_jni.c)
target_include_directories(vsmp3 PRIVATE lame/include)
target_compile_options(vsmp3 PRIVATE -O2 -Wall)
target_link_libraries(vsmp3 mp3lame log)
target_link_options(vsmp3 PRIVATE "-Wl,-z,max-page-size=16384")
