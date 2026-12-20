# The native side of RomM in RetroArch, included by ../../phoenix-common/jni/Android.mk: the engine
# (libromm.so, built by RomM-On-Demand's build-libromm.sh), and the RomM kit with what connects it
# to RetroArch's file layer. These need C++17, unlike RetroArch.
LOCAL_PATH := $(call my-dir)
ROMM_ROOT  := $(LOCAL_PATH)/../../../..
ROMM_KIT   := $(ROMM_ROOT)/deps/RomM-On-Demand

include $(CLEAR_VARS)
LOCAL_MODULE            := romm
LOCAL_SRC_FILES         := ../sdk/lib/$(TARGET_ARCH_ABI)/libromm.so
LOCAL_EXPORT_C_INCLUDES := $(ROMM_KIT)/include
include $(PREBUILT_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE           := romm-source
LOCAL_SRC_FILES        := \
	$(ROMM_KIT)/android/native/RomMEngine.cpp \
	$(ROMM_KIT)/android/native/RomMJni.cpp \
	$(ROMM_KIT)/android/native/RomMLaunch.cpp \
	$(ROMM_KIT)/android/native/RomMStreamStats.cpp \
	$(ROMM_KIT)/android/native/RomMWait.cpp \
	$(ROMM_ROOT)/romm/romm_files.cpp \
	$(ROMM_ROOT)/romm/romm_source.cpp
LOCAL_C_INCLUDES       := \
	$(ROMM_KIT)/include \
	$(ROMM_KIT)/android/native \
	$(ROMM_ROOT)/libretro-common/include \
	$(ROMM_ROOT)/romm
LOCAL_CPPFLAGS         := -std=c++17 -fexceptions -Wall
LOCAL_SHARED_LIBRARIES := romm
LOCAL_EXPORT_LDLIBS    := -llog
include $(BUILD_STATIC_LIBRARY)
