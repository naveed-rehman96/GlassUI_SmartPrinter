cmake_minimum_required(VERSION 3.22.1)
project("quiz_keys")

add_library(quiz_keys SHARED quiz_keys.cpp)
target_compile_definitions(quiz_keys PRIVATE OPENAI_API_KEY="${OPENAI_API_KEY}")

find_library(log-lib log)
target_link_libraries(quiz_keys ${log-lib})

# Required by Google Play for Android 15+ (16 KB page-size devices)
target_link_options(quiz_keys PRIVATE "-Wl,-z,max-page-size=16384")
