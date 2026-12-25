LOCAL_PATH := $(call my-dir)

include $(CLEAR_VARS)
LOCAL_MODULE := sodium
LOCAL_SRC_FILES := $(SODIUM_DIR)/$(TARGET_ARCH_ABI)/libsodium.a
LOCAL_EXPORT_C_INCLUDES := $(SODIUM_DIR)/$(TARGET_ARCH_ABI)/include
include $(PREBUILT_STATIC_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := lilo_sodium
LOCAL_SRC_FILES := backup_sodium.c
LOCAL_STATIC_LIBRARIES := sodium
LOCAL_CFLAGS := -std=c11 -Wall -Wextra -Werror -fvisibility=hidden
LOCAL_LDFLAGS := -Wl,--exclude-libs,ALL,-z,max-page-size=16384
include $(BUILD_SHARED_LIBRARY)
