/*
    LibrePods - AirPods liberated from Apple’s ecosystem
    Copyright (C) 2025 LibrePods contributors

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>.
*/

#include <android/log.h>
#include <cstring>
#include <string>
#include <string_view>
#include <vector>
#include <fcntl.h>
#include <unistd.h>
#include <sys/stat.h>
#include <elf.h>
#include <atomic>
#include <cerrno>
#include <limits>
#include <mutex>
#include <jni.h>

#include "l2c_fcr_hook.h"

extern "C" {
#include "xz.h"
}

#define LOG_TAG "LibrePodsHook"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

static HookFunType hook_func = nullptr;

using L2cChkChanModes = uint8_t (*)(void *);
static L2cChkChanModes original_l2c_fcr_chk_chan_modes = nullptr;
static L2cChkChanModes original_qti_l2c_fcr_chk_chan_modes = nullptr;

static tBTA_STATUS (*original_BTA_DmSetLocalDiRecord)(tSDP_DI_RECORD *, uint32_t *) = nullptr;
static tBTA_STATUS (*original_QTI_DmSetLocalDiRecord)(tSDP_DI_RECORD *, uint32_t *) = nullptr;

// The newer BTA wrapper returns bool and keeps the record handle on its stack.
// Its SDP registration function still returns a 16-bit status and an output handle.
using SdpSetLocalDiRecord = uint16_t (*)(const tSDP_DI_RECORD *, uint32_t *);
static SdpSetLocalDiRecord original_SDP_SetLocalDiRecord = nullptr;
static SdpSetLocalDiRecord original_QTI_SDP_SetLocalDiRecord = nullptr;
static constexpr uint16_t SDP_GENERIC_ERROR = 7;
static constexpr char BTA_DI_RECORD_WITHOUT_HANDLE[] = "_Z22BTA_DmSetLocalDiRecordP15t_sdp_di_record";
static constexpr char SDP_DI_RECORD_WITH_HANDLE[] = "_Z20SDP_SetLocalDiRecordPK15t_sdp_di_recordPj";

// AOSP sdp_db.cc: values are copied synchronously from a big-endian byte stream.
using SdpAddAttribute = bool (*)(uint32_t, uint16_t, uint8_t, uint32_t, uint8_t *);
static SdpAddAttribute sdpAddAttribute = nullptr;
static SdpAddAttribute qtiSdpAddAttribute = nullptr;

static std::atomic<bool> enableSdpHook(false);

uint8_t fake_l2c_fcr_chk_chan_modes(void *p_ccb) {
    return 1;
}

static uint8_t fake_qti_l2c_fcr_chk_chan_modes(void *p_ccb) {
    return 1;
}

static bool installChkChanModesHook(const char *libname, uintptr_t target) {
    const bool qti = !strcmp(libname, "libbluetooth_qti.so");
    L2cChkChanModes *original = qti ? &original_qti_l2c_fcr_chk_chan_modes
                                    : &original_l2c_fcr_chk_chan_modes;
    if (*original) return true;
    void *replacement = reinterpret_cast<void *>(
            qti ? fake_qti_l2c_fcr_chk_chan_modes : fake_l2c_fcr_chk_chan_modes);
    const int result = hook_func(reinterpret_cast<void *>(target), replacement,
                                 reinterpret_cast<void **>(original));
    if (result != 0 || !*original) {
        LOGE("%s: l2c_fcr_chk_chan_modes hook failed (result=%d)", libname, result);
        return false;
    }
    return true;
}

static void advertiseTipiCapability(uint32_t handle, SdpAddAttribute add_attribute) {
    if (!add_attribute) {
        LOGE("TiPi SDP capability unavailable: SDP_AddAttribute was not resolved");
        return;
    }

    // iOS 16 bluetoothd: local DID setup at sub_1003EB5EC, registration at
    // sub_1000CCDB0, and TiPi feature 31 at sub_10038A964. Its OI_UINT64 is
    // {ms32, ls32}; the ls32 low bit becomes the final byte on the wire.
    // Advertise only the implemented TiPi support, not the complete iOS mask.
    uint8_t features[] = {0, 0, 0, 0};
    uint8_t version[] = {0, 1};
    uint8_t extended_features[] = {0, 0, 0, 0, 0, 0, 0, 1};
    constexpr uint8_t unsigned_integer = 1;
    const bool added =
            add_attribute(handle, 0xA000, unsigned_integer, sizeof(features), features) &&
            add_attribute(handle, 0xAFFF, unsigned_integer, sizeof(version), version) &&
            add_attribute(handle, 0xA001, unsigned_integer, sizeof(extended_features), extended_features);
    LOGI("TiPi SDP capability registered=%d handle=0x%x", added, handle);
}

template <typename Record, typename Status>
static Status setLocalDiRecord(Record *p_device_info, uint32_t *p_handle,
                               Status (*original)(Record *, uint32_t *),
                               SdpAddAttribute add_attribute, Status failure) {
    if (!original) {
        LOGE("SDP Device ID registration: original function unavailable");
        return failure;
    }

    const bool spoof_apple = enableSdpHook.load(std::memory_order_relaxed) && p_device_info;
    tSDP_DI_RECORD device_info{};
    if (spoof_apple) {
        // Registration consumes the record synchronously; keep the caller's identity intact.
        device_info = *p_device_info;
        device_info.vendor = 0x004C;
        device_info.vendor_id_source = 0x0001;
        p_device_info = &device_info;
    }

    // Registration has side effects. In particular, logging must not invoke it again.
    const Status status = original(p_device_info, p_handle);
    if (spoof_apple && device_info.primary_record && status == 0 &&
        p_handle && *p_handle) {
        advertiseTipiCapability(*p_handle, add_attribute);
    }
    LOGI("SDP Device ID registration: spoof_apple=%d, status=%d", spoof_apple, status);
    return status;
}

tBTA_STATUS fake_BTA_DmSetLocalDiRecord(tSDP_DI_RECORD *record, uint32_t *handle) {
    return setLocalDiRecord(record, handle, original_BTA_DmSetLocalDiRecord, sdpAddAttribute, BTA_FAILURE);
}

static tBTA_STATUS fake_QTI_DmSetLocalDiRecord(tSDP_DI_RECORD *record, uint32_t *handle) {
    return setLocalDiRecord(record, handle, original_QTI_DmSetLocalDiRecord, qtiSdpAddAttribute, BTA_FAILURE);
}

static uint16_t fake_SDP_SetLocalDiRecord(const tSDP_DI_RECORD *record, uint32_t *handle) {
    return setLocalDiRecord(record, handle, original_SDP_SetLocalDiRecord, sdpAddAttribute, SDP_GENERIC_ERROR);
}

static uint16_t fake_QTI_SDP_SetLocalDiRecord(const tSDP_DI_RECORD *record, uint32_t *handle) {
    return setLocalDiRecord(record, handle, original_QTI_SDP_SetLocalDiRecord, qtiSdpAddAttribute, SDP_GENERIC_ERROR);
}

static bool decompressXZ(const uint8_t *input, size_t input_size, std::vector<uint8_t> &output) {

    static std::once_flag crc32_init_flag;
    std::call_once(crc32_init_flag, [] { xz_crc32_init(); });
#ifdef XZ_USE_CRC64
    static std::once_flag crc64_init_flag;
    std::call_once(crc64_init_flag, [] { xz_crc64_init(); });
#endif

    constexpr size_t max_output_size = 64U << 20;
    struct xz_dec *dec = xz_dec_init(XZ_DYNALLOC, max_output_size);
    if (!dec) {
        LOGE("decompressXZ: xz_dec_init failed");
        return false;
    }

    struct xz_buf buf{};
    buf.in = input;
    buf.in_pos = 0;
    buf.in_size = input_size;

    size_t initial_size = input_size <= max_output_size / 8 ? input_size * 8 : max_output_size;
    if (initial_size == 0) initial_size = 4096;
    output.resize(initial_size);

    buf.out = output.data();
    buf.out_pos = 0;
    buf.out_size = output.size();

    while (true) {
        enum xz_ret ret = xz_dec_run(dec, &buf);

        if (ret == XZ_STREAM_END)
            break;

        if (ret != XZ_OK) {
            LOGE("decompressXZ: xz_dec_run error %d", ret);
            xz_dec_end(dec);
            return false;
        }

        if (buf.out_pos == buf.out_size) {
            size_t old = output.size();
            if (old >= max_output_size) {
                LOGE("decompressXZ: output exceeds %zu bytes", max_output_size);
                xz_dec_end(dec);
                return false;
            }
            output.resize(std::min(old * 2, max_output_size));
            buf.out = output.data();
            buf.out_size = output.size();
        }
    }

    output.resize(buf.out_pos);
    xz_dec_end(dec);
    return true;
}

static bool getLibraryPath(const char *name, std::string &out) {
    FILE *fp = fopen("/proc/self/maps", "r");
    if (!fp) {
        LOGE("getLibraryPath: fopen failed");
        return false;
    }

    char line[1024];

    while (fgets(line, sizeof(line), fp)) {
        if (strstr(line, name)) {
            char *path = strchr(line, '/');
            if (path) {
                out = path;
                const size_t newline = out.find('\n');
                if (newline == std::string::npos) continue;
                out.erase(newline);
                fclose(fp);
                return true;
            }
        }
    }

    fclose(fp);
    return false;
}

static uintptr_t getModuleBase(const char *name) {
    FILE *fp = fopen("/proc/self/maps", "r");
    if (!fp) {
        LOGE("getModuleBase: fopen failed");
        return 0;
    }

    char line[1024];
    uintptr_t base = 0;

    while (fgets(line, sizeof(line), fp)) {
        if (strstr(line, name)) {
            base = strtoull(line, nullptr, 16);
            break;
        }
    }

    fclose(fp);
    return base;
}

enum class SymbolMatch { Substring, Prefix, Exact };

static bool validSectionTable(const std::vector<uint8_t> &elf, const Elf64_Ehdr *eh,
                              const Elf64_Shdr **out_shdr, const char **out_shstr) {
    if (elf.size() < sizeof(Elf64_Ehdr)) return false;
    if (memcmp(eh->e_ident, ELFMAG, SELFMAG) != 0) return false;
    if (eh->e_ident[EI_CLASS] != ELFCLASS64) return false;
    if (eh->e_shentsize != sizeof(Elf64_Shdr)) return false;
    if (eh->e_shoff == 0 || eh->e_shnum == 0 || eh->e_shstrndx >= eh->e_shnum) return false;
    if (eh->e_shoff > elf.size() ||
        static_cast<uint64_t>(eh->e_shnum) > (elf.size() - eh->e_shoff) / eh->e_shentsize) {
        return false;
    }
    auto section = [&](uint64_t index) -> const Elf64_Shdr * {
        return reinterpret_cast<const Elf64_Shdr *>(elf.data() + eh->e_shoff +
                                                    index * eh->e_shentsize);
    };
    const Elf64_Shdr *shstr_hdr_ptr = section(eh->e_shstrndx);
    if (!shstr_hdr_ptr) return false;
    const Elf64_Shdr &shstr_hdr = *shstr_hdr_ptr;
    if (shstr_hdr.sh_offset > elf.size() || shstr_hdr.sh_size > elf.size() - shstr_hdr.sh_offset) {
        return false;
    }
    *out_shdr = section(0);
    *out_shstr = reinterpret_cast<const char *>(elf.data() + shstr_hdr.sh_offset);
    return true;
}

static bool validSectionBounds(const std::vector<uint8_t> &elf, const Elf64_Shdr &section,
                               size_t entry_size, const uint8_t **out_data, size_t *out_count) {
    if (section.sh_offset > elf.size() || section.sh_size > elf.size() - section.sh_offset) return false;
    if (entry_size == 0 || section.sh_size % entry_size != 0) return false;
    *out_data = elf.data() + section.sh_offset;
    *out_count = section.sh_size / entry_size;
    return true;
}

static bool validStringName(const std::vector<uint8_t> &elf, const char *strings,
                            uint64_t shstr_offset, uint64_t shstr_size, uint32_t name_offset) {
    if (name_offset >= shstr_size) return false;
    const char *start = strings + name_offset;
    const char *limit = reinterpret_cast<const char *>(elf.data() + shstr_offset + shstr_size);
    return memchr(start, '\0', static_cast<size_t>(limit - start)) != nullptr;
}

static bool matchesSymbol(std::string_view name, std::string_view pattern, SymbolMatch match) {
    switch (match) {
        case SymbolMatch::Substring: return name.find(pattern) != std::string_view::npos;
        case SymbolMatch::Prefix: return name.starts_with(pattern);
        case SymbolMatch::Exact: return name == pattern;
    }
    return false;
}

static uint64_t
findSymbolOffsetDynsym(const std::vector<uint8_t> &elf, const char *pattern,
                       SymbolMatch match = SymbolMatch::Substring, std::string *matched_name = nullptr) {

    if (elf.size() < sizeof(Elf64_Ehdr)) return 0;
    auto *eh = reinterpret_cast<const Elf64_Ehdr *>(elf.data());
    const Elf64_Shdr *shdr = nullptr;
    const char *shstr = nullptr;
    if (!validSectionTable(elf, eh, &shdr, &shstr)) {
        LOGE("findSymbolOffsetDynsym: invalid ELF section table");
        return 0;
    }
    const Elf64_Shdr &shstr_hdr = shdr[eh->e_shstrndx];

    const Elf64_Shdr *dynsym = nullptr;
    const Elf64_Shdr *dynstr = nullptr;

    for (int i = 0; i < eh->e_shnum; ++i) {
        if (!validStringName(elf, shstr, shstr_hdr.sh_offset, shstr_hdr.sh_size, shdr[i].sh_name)) {
            LOGE("findSymbolOffsetDynsym: section name out of bounds");
            return 0;
        }
        const char *secname = shstr + shdr[i].sh_name;

        if (!strcmp(secname, ".dynsym"))
            dynsym = &shdr[i];
        if (!strcmp(secname, ".dynstr"))
            dynstr = &shdr[i];
    }

    if (!dynsym || !dynstr) {
        LOGE("findSymbolOffsetDynsym: dynsym or dynstr not found");
        return 0;
    }

    const uint8_t *symbols_bytes = nullptr;
    const uint8_t *strings_bytes = nullptr;
    size_t count = 0;
    size_t string_count = 0;
    if (!validSectionBounds(elf, *dynsym, sizeof(Elf64_Sym), &symbols_bytes, &count) ||
        !validSectionBounds(elf, *dynstr, 1, &strings_bytes, &string_count)) {
        LOGE("findSymbolOffsetDynsym: symbol or string table out of bounds");
        return 0;
    }
    auto *symbols = reinterpret_cast<const Elf64_Sym *>(symbols_bytes);
    const char *strings = reinterpret_cast<const char *>(strings_bytes);

    for (size_t i = 0; i < count; ++i) {
        if (symbols[i].st_name >= string_count) continue;
        const char *name = strings + symbols[i].st_name;
        if (memchr(name, '\0', string_count - symbols[i].st_name) == nullptr) continue;

        if (symbols[i].st_shndx != SHN_UNDEF && ELF64_ST_TYPE(symbols[i].st_info) == STT_FUNC &&
            matchesSymbol(name, pattern, match)) {

            if (matched_name) *matched_name = name;
            return symbols[i].st_value;
        }
    }

    return 0;
}

static uint64_t findSymbolOffset(const std::vector<uint8_t> &elf, const char *pattern,
                                 SymbolMatch match = SymbolMatch::Substring, std::string *matched_name = nullptr) {

    if (elf.size() < sizeof(Elf64_Ehdr)) return 0;
    auto *eh = reinterpret_cast<const Elf64_Ehdr *>(elf.data());
    const Elf64_Shdr *shdr = nullptr;
    const char *shstr = nullptr;
    if (!validSectionTable(elf, eh, &shdr, &shstr)) {
        LOGE("findSymbolOffset: invalid ELF section table");
        return 0;
    }
    const Elf64_Shdr &shstr_hdr = shdr[eh->e_shstrndx];

    const Elf64_Shdr *symtab = nullptr;
    const Elf64_Shdr *strtab = nullptr;

    for (int i = 0; i < eh->e_shnum; ++i) {
        if (!validStringName(elf, shstr, shstr_hdr.sh_offset, shstr_hdr.sh_size, shdr[i].sh_name)) {
            LOGE("findSymbolOffset: section name out of bounds");
            return 0;
        }
        const char *secname = shstr + shdr[i].sh_name;
        if (!strcmp(secname, ".symtab"))
            symtab = &shdr[i];
        if (!strcmp(secname, ".strtab"))
            strtab = &shdr[i];
    }

    if (!symtab || !strtab) {
        LOGE("findSymbolOffset: symtab or strtab not found");
        return 0;
    }
    const uint8_t *symbols_bytes = nullptr;
    const uint8_t *strings_bytes = nullptr;
    size_t count = 0;
    size_t string_count = 0;
    if (!validSectionBounds(elf, *symtab, sizeof(Elf64_Sym), &symbols_bytes, &count) ||
        !validSectionBounds(elf, *strtab, 1, &strings_bytes, &string_count)) {
        LOGE("findSymbolOffset: symbol or string table out of bounds");
        return 0;
    }
    auto *symbols = reinterpret_cast<const Elf64_Sym *>(symbols_bytes);
    const char *strings = reinterpret_cast<const char *>(strings_bytes);

    for (size_t i = 0; i < count; ++i) {
        if (symbols[i].st_name >= string_count) continue;
        const char *name = strings + symbols[i].st_name;
        if (memchr(name, '\0', string_count - symbols[i].st_name) == nullptr) continue;

        if (symbols[i].st_shndx != SHN_UNDEF && ELF64_ST_TYPE(symbols[i].st_info) == STT_FUNC &&
            matchesSymbol(name, pattern, match)) {

            if (matched_name) *matched_name = name;
            return symbols[i].st_value;
        }
    }

    return 0;
}

static bool isLegacyTwoArgBtaDiRecordSymbol(const char *name) {
    // The Android 17 one-argument bool ABI cannot use the legacy status/handle hook.
    return name && (!strcmp(name, "_Z22BTA_DmSetLocalDiRecordP15t_sdp_di_recordPj") ||
                    !strcmp(name, "_Z22BTA_DmSetLocalDiRecordPK15t_sdp_di_recordPj") ||
                    !strcmp(name, "_Z22BTA_DmSetLocalDiRecordP14tSDP_DI_RECORDPj") ||
                    !strcmp(name, "_Z22BTA_DmSetLocalDiRecordPK14tSDP_DI_RECORDPj"));
}

template <typename RegisterDiRecord>
static bool installDiRecordHook(const char *libname, const char *api, uintptr_t target,
                                uintptr_t writer, RegisterDiRecord replacement,
                                RegisterDiRecord &original, SdpAddAttribute &add_attribute) {
    if (original) return true;
    add_attribute = reinterpret_cast<SdpAddAttribute>(writer);
    const int result = hook_func(reinterpret_cast<void *>(target),
                                 reinterpret_cast<void *>(replacement),
                                 reinterpret_cast<void **>(&original));
    return result == 0 && original;
}

static bool hookLibrary(const char *libname) {
    if (!hook_func) {
        LOGE("hook_func not initialized");
        return false;
    }

    std::string path;
    if (!getLibraryPath(libname, path)) {
        LOGE("Failed to locate %s", libname);
        return false;
    }

    int fd = open(path.c_str(), O_RDONLY);
    if (fd < 0) {
        LOGE("hookLibrary: open failed");
        return false;
    }

    struct stat st{};
    if (fstat(fd, &st) != 0) {
        LOGE("hookLibrary: fstat failed");
        close(fd);
        return false;
    }
    if (st.st_size <= 0 || static_cast<uint64_t>(st.st_size) > std::numeric_limits<size_t>::max()) {
        LOGE("hookLibrary: invalid file size");
        close(fd);
        return false;
    }

    std::vector<uint8_t> file(static_cast<size_t>(st.st_size));
    size_t total_read = 0;
    while (total_read < file.size()) {
        const ssize_t n = read(fd, file.data() + total_read, file.size() - total_read);
        if (n > 0) {
            total_read += static_cast<size_t>(n);
        } else if (n == 0) {
            break;
        } else if (errno != EINTR) {
            LOGE("hookLibrary: read failed");
            close(fd);
            return false;
        }
    }
    close(fd);
    if (total_read != file.size()) {
        LOGE("hookLibrary: short read");
        return false;
    }

    if (file.size() < sizeof(Elf64_Ehdr)) {
        LOGE("hookLibrary: file too small for ELF header");
        return false;
    }
    auto *eh = reinterpret_cast<const Elf64_Ehdr *>(file.data());
    const Elf64_Shdr *shdr = nullptr;
    const char *shstr = nullptr;
    if (!validSectionTable(file, eh, &shdr, &shstr)) {
        LOGE("hookLibrary: invalid ELF section table");
        return false;
    }
    const Elf64_Shdr &shstr_hdr = shdr[eh->e_shstrndx];

    uint64_t chk_offset = 0;
    uint64_t bta_offset = 0;
    std::string bta_symbol;
    uint64_t sdp_registration_offset = 0;
    uint64_t add_attribute_offset = 0;

    for (uint64_t i = 0; i < eh->e_shnum; ++i) {
        if (!validStringName(file, shstr, shstr_hdr.sh_offset, shstr_hdr.sh_size, shdr[i].sh_name)) {
            LOGE("hookLibrary: section name out of bounds");
            return false;
        }
        if (!strcmp(shstr + shdr[i].sh_name, ".gnu_debugdata")) {
            if (shdr[i].sh_offset > file.size() || shdr[i].sh_size > file.size() - shdr[i].sh_offset) {
                LOGE("hookLibrary: .gnu_debugdata out of bounds");
                return false;
            }
            std::vector<uint8_t> compressed(file.begin() + shdr[i].sh_offset,
                                            file.begin() + shdr[i].sh_offset + shdr[i].sh_size);

            std::vector<uint8_t> decompressed;

            if (decompressXZ(compressed.data(), compressed.size(), decompressed)) {

                chk_offset = findSymbolOffset(decompressed, "l2c_fcr_chk_chan_modes");

                bta_offset = findSymbolOffset(decompressed, "BTA_DmSetLocalDiRecord",
                                              SymbolMatch::Substring, &bta_symbol);
                sdp_registration_offset = findSymbolOffset(decompressed, SDP_DI_RECORD_WITH_HANDLE,
                                                           SymbolMatch::Exact);
                // The mangled name length excludes SDP_AddAttributeToRecord,
                // whose first argument is a record pointer rather than a handle.
                add_attribute_offset = findSymbolOffset(decompressed, "_Z16SDP_AddAttribute", SymbolMatch::Prefix);
            } else {
                LOGE("debugdata decompress failed");
            }

            break;
        }
    }

    if (!chk_offset) {
        chk_offset = findSymbolOffsetDynsym(file, "l2c_fcr_chk_chan_modes");
    }

    if (!bta_offset) {
        bta_offset = findSymbolOffsetDynsym(file, "BTA_DmSetLocalDiRecord",
                                            SymbolMatch::Substring, &bta_symbol);
    }
    if (bta_symbol == BTA_DI_RECORD_WITHOUT_HANDLE && !sdp_registration_offset) {
        sdp_registration_offset = findSymbolOffsetDynsym(file, SDP_DI_RECORD_WITH_HANDLE,
                                                        SymbolMatch::Exact);
    }
    if (!add_attribute_offset) {
        add_attribute_offset = findSymbolOffsetDynsym(file, "_Z16SDP_AddAttribute", SymbolMatch::Prefix);
    }

    uintptr_t base = getModuleBase(libname);
    if (!base) {
        LOGE("hookLibrary: getModuleBase failed");
        return false;
    }

    if (chk_offset) {
        installChkChanModesHook(libname, base + chk_offset);
    }

    // JNI and QTI can coexist. Use the registration and writer from the same stack.
    const bool qti = !strcmp(libname, "libbluetooth_qti.so");
    auto &add_attribute = qti ? qtiSdpAddAttribute : sdpAddAttribute;
    const uintptr_t writer = add_attribute_offset ? base + add_attribute_offset : 0;
    bool sdp_hooked = false;
    if (isLegacyTwoArgBtaDiRecordSymbol(bta_symbol.c_str())) {
        sdp_hooked = installDiRecordHook(
                libname, "BTA Device ID", base + bta_offset, writer,
                qti ? fake_QTI_DmSetLocalDiRecord : fake_BTA_DmSetLocalDiRecord,
                qti ? original_QTI_DmSetLocalDiRecord : original_BTA_DmSetLocalDiRecord,
                add_attribute);
    } else if (bta_symbol == BTA_DI_RECORD_WITHOUT_HANDLE && sdp_registration_offset) {
        sdp_hooked = installDiRecordHook(
                libname, "SDP Device ID", base + sdp_registration_offset, writer,
                qti ? fake_QTI_SDP_SetLocalDiRecord : fake_SDP_SetLocalDiRecord,
                qti ? original_QTI_SDP_SetLocalDiRecord : original_SDP_SetLocalDiRecord,
                add_attribute);
    } else if (bta_offset) {
        LOGI("Skipping SDP hook: no supported DI registration ABI for %s in %s",
             bta_symbol.c_str(), libname);
    }

    return chk_offset || sdp_hooked;
}

static void on_library_loaded(const char *name, void *) {
    if (strstr(name, "libbluetooth_jni.so")) {
        hookLibrary("libbluetooth_jni.so");
    }

    if (strstr(name, "libbluetooth_qti.so")) {
        hookLibrary("libbluetooth_qti.so");
    }
}

extern "C" [[gnu::visibility("default")]]
[[gnu::used]]
NativeOnModuleLoaded native_init(const NativeAPIEntries *entries) {
    if (!entries || !entries->hook_func) {
        LOGE("native_init: hook_func unavailable");
        return nullptr;
    }
    hook_func = (HookFunType) entries->hook_func;
    LOGI("LibrePodsNativeHook initialized, sdp hook enabled: %d",
         enableSdpHook.load(std::memory_order_relaxed));
    return on_library_loaded;
}

extern "C" JNIEXPORT void JNICALL
Java_me_kavishdevar_librepods_utils_NativeBridge_setSdpHook(JNIEnv *, jobject thiz,
                                                            jboolean enable) {
    enableSdpHook.store(enable, std::memory_order_relaxed);

    LOGI("sdp hook enabled: %d", enable);
}
