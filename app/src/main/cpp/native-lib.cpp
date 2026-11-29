#include <jni.h>
#include <cstdint>
#include <cstring>

namespace {
// XOR-encoded AES master key bytes (never stored as plaintext string in .rodata)
constexpr uint8_t kMask[8] = {0x5A, 0x3C, 0x71, 0x19, 0x6E, 0x24, 0x4D, 0x83};
constexpr uint8_t kEncodedKey[34] = {
    'P' ^ 0x5A, 'A' ^ 0x3C, 'O' ^ 0x71, '_' ^ 0x19,
    'V' ^ 0x6E, '2' ^ 0x24, 'R' ^ 0x4D, 'A' ^ 0x83,
    'Y' ^ 0x5A, '_' ^ 0x3C, 'N' ^ 0x71, 'E' ^ 0x19,
    'T' ^ 0x6E, '_' ^ 0x24, 'A' ^ 0x4D, 'E' ^ 0x83,
    'S' ^ 0x5A, '2' ^ 0x3C, '5' ^ 0x71, '6' ^ 0x19,
    '_' ^ 0x6E, 'L' ^ 0x24, 'O' ^ 0x4D, 'C' ^ 0x83,
    'K' ^ 0x5A, '_' ^ 0x3C, 'K' ^ 0x71, 'E' ^ 0x19,
    'Y' ^ 0x6E, '_' ^ 0x24, '2' ^ 0x4D, '0' ^ 0x83,
    '2' ^ 0x5A, '6' ^ 0x3C
};
}  // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_example_core_NativeKeyBridge_nativeGetLockKey(
    JNIEnv* env,
    jobject /* thiz */
) {
    char buffer[35];
    for (int i = 0; i < 34; ++i) {
        buffer[i] = static_cast<char>(kEncodedKey[i] ^ kMask[i % 8]);
    }
    buffer[34] = '\0';
    jstring result = env->NewStringUTF(buffer);
    std::memset(buffer, 0, sizeof(buffer));
    return result;
}
