# Adds our front end to Dolphin's own build. Passed as CMAKE_PROJECT_INCLUDE, because Dolphin's CMake only works as the
# top project. Adapted from PokeDaisy by Lidor Itzhari (GPLv3).
if(CMAKE_CURRENT_SOURCE_DIR STREQUAL CMAKE_SOURCE_DIR)
  include_guard(GLOBAL)
  file(READ "${CMAKE_SOURCE_DIR}/Source/Core/Core/IOS/IOSC.cpp" EG_IOSC)
  string(FIND "${EG_IOSC}" "EG_NO_BUILTIN_KEYS" EG_KEYS_OUT)
  if(EG_KEYS_OUT EQUAL -1)
    message(FATAL_ERROR "garden/patches/dolphin.patch is not applied. Use tools/build-garden.sh.")
  endif()
  set(EMERALD_GARDEN ON)
  add_compile_definitions(EMERALD_GARDEN)
  if(NOT ANDROID)
    add_compile_definitions(EMERALD_GARDEN_WINDOW)
  endif()
  cmake_language(EVAL CODE
    "cmake_language(DEFER DIRECTORY [[${CMAKE_SOURCE_DIR}]] CALL include [[${CMAKE_CURRENT_LIST_DIR}/garden.cmake]])")
endif()
