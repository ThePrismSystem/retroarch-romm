# Tests of the RomM code that run on a PC: make -C romm/tests check
ROOT   := ../..
COMM   := $(ROOT)/libretro-common
OUT    ?= build
CFLAGS += -std=gnu99 -Wall -Wextra -Wno-unused-parameter -g -fsanitize=address,undefined \
	-DRARCH_INTERNAL -DHAVE_ROMM -D_FILE_OFFSET_BITS=64 -I$(COMM)/include

VFS_SRC := vfs_romm_test.c \
	$(COMM)/vfs/vfs_implementation.c $(COMM)/vfs/vfs_implementation_romm.c \
	$(COMM)/streams/file_stream.c $(COMM)/file/file_path.c $(COMM)/file/file_path_io.c \
	$(COMM)/string/stdstring.c $(COMM)/encodings/encoding_utf.c $(COMM)/time/rtime.c \
	$(COMM)/compat/compat_strl.c $(COMM)/compat/fopen_utf8.c

check: $(OUT)/vfs_romm_test $(OUT)/romm_files_test
	$(OUT)/vfs_romm_test
	$(OUT)/romm_files_test

$(OUT)/vfs_romm_test: $(VFS_SRC) $(COMM)/include/vfs/vfs_implementation_romm.h
	@mkdir -p $(OUT)
	$(CC) $(CFLAGS) -o $@ $(VFS_SRC)

$(OUT)/romm_files_test: romm_files_test.cpp ../romm_files.cpp ../romm_files.h
	@mkdir -p $(OUT)
	$(CXX) -std=c++17 -Wall -Wextra -g -fsanitize=address,undefined -o $@ romm_files_test.cpp ../romm_files.cpp

clean:
	rm -rf $(OUT)

.PHONY: check clean
