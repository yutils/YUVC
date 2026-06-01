#----------------------------------------------------------------
# Generated CMake target import file for configuration "RelWithDebInfo".
#----------------------------------------------------------------

# Commands may need to know the format version.
set(CMAKE_IMPORT_FILE_VERSION 1)

# Import target "uvc" for configuration "RelWithDebInfo"
set_property(TARGET uvc APPEND PROPERTY IMPORTED_CONFIGURATIONS RELWITHDEBINFO)
set_target_properties(uvc PROPERTIES
  IMPORTED_LINK_INTERFACE_LIBRARIES_RELWITHDEBINFO "LIBUSB_LIBRARY_NAMES-NOTFOUND"
  IMPORTED_LOCATION_RELWITHDEBINFO "C:/Program Files (x86)/libuvc/lib/libuvc.so"
  IMPORTED_SONAME_RELWITHDEBINFO "libuvc.so"
  )

list(APPEND _IMPORT_CHECK_TARGETS uvc )
list(APPEND _IMPORT_CHECK_FILES_FOR_uvc "C:/Program Files (x86)/libuvc/lib/libuvc.so" )

# Commands beyond this point should not need to know the version.
set(CMAKE_IMPORT_FILE_VERSION)
