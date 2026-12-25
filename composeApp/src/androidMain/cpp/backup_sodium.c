#include <jni.h>
#include <sodium.h>
#include <stdlib.h>

typedef crypto_secretstream_xchacha20poly1305_state stream_state;
#define SALT_BYTES crypto_pwhash_SALTBYTES
#define HEADER_BYTES (SALT_BYTES + crypto_secretstream_xchacha20poly1305_HEADERBYTES)
#define OVERHEAD crypto_secretstream_xchacha20poly1305_ABYTES
#define CHUNK_BYTES 65536

static void fail(JNIEnv *env, const char *type, const char *message) {
    jclass exception = (*env)->FindClass(env, type);
    if (exception != NULL) (*env)->ThrowNew(env, exception, message);
}

static jsize length(JNIEnv *env, jbyteArray array) {
    return array == NULL ? -1 : (*env)->GetArrayLength(env, array);
}

// Keep the derived key native. The caller owns a private, short-lived copy of the
// stream state instead of a native pointer that could outlive a cancelled call.
JNIEXPORT jbyteArray JNICALL
Java_com_sepideh_lilo_backup_data_crypto_AndroidSodium_initialize(
        JNIEnv *env, jobject self, jbyteArray passphrase, jbyteArray header, jboolean encrypt) {
    (void) self;
    const jsize n = length(env, passphrase);
    if (n <= 0 || n > 4096 || length(env, header) != HEADER_BYTES) {
        fail(env, "java/lang/IllegalArgumentException", "Invalid backup crypto input");
        return NULL;
    }
    if (sodium_init() < 0) {
        fail(env, "java/lang/IllegalStateException", "Sodium initialization failed");
        return NULL;
    }

    jbyteArray result = NULL;
    stream_state state = {0};
    unsigned char prefix[HEADER_BYTES], key[crypto_secretstream_xchacha20poly1305_KEYBYTES];
    char password[4096];
    (*env)->GetByteArrayRegion(env, passphrase, 0, n, (jbyte *) password);
    if ((*env)->ExceptionCheck(env)) goto cleanup;
    if (encrypt) {
        randombytes_buf(prefix, SALT_BYTES);
    } else {
        (*env)->GetByteArrayRegion(env, header, 0, HEADER_BYTES, (jbyte *) prefix);
        if ((*env)->ExceptionCheck(env)) goto cleanup;
    }
    // Provisional mobile profile. Never use an unchecked work factor from a file.
    if (crypto_pwhash(key, sizeof key, password, n, prefix, 3, 64U * 1024U * 1024U,
                      crypto_pwhash_ALG_ARGON2ID13) != 0) {
        fail(env, "java/lang/IllegalStateException", "Backup key derivation failed");
        goto cleanup;
    }
    unsigned char *stream_header = prefix + SALT_BYTES;
    int status = encrypt
        ? crypto_secretstream_xchacha20poly1305_init_push(&state, stream_header, key)
        : crypto_secretstream_xchacha20poly1305_init_pull(&state, stream_header, key);
    if (status != 0) {
        fail(env, "java/lang/IllegalStateException", "Backup stream initialization failed");
        goto cleanup;
    }
    if (encrypt) {
        (*env)->SetByteArrayRegion(env, header, 0, HEADER_BYTES, (jbyte *) prefix);
        if ((*env)->ExceptionCheck(env)) goto cleanup;
    }
    result = (*env)->NewByteArray(env, sizeof state);
    if (result != NULL) (*env)->SetByteArrayRegion(env, result, 0, sizeof state, (jbyte *) &state);
cleanup:
    sodium_memzero(password, sizeof password);
    sodium_memzero(key, sizeof key);
    sodium_memzero(&state, sizeof state);
    return result;
}

JNIEXPORT jboolean JNICALL
Java_com_sepideh_lilo_backup_data_crypto_AndroidSodium_transform(
        JNIEnv *env, jobject self, jbyteArray state_bytes, jbyteArray input, jint size,
        jbyteArray output, jbyteArray associated_data, jboolean encrypt, jboolean final) {
    (void) self;
    const jsize ad_size = length(env, associated_data);
    if (length(env, state_bytes) != (jsize) sizeof(stream_state) ||
        ad_size < 0 || ad_size > 4096 || size < 0 || size > length(env, input) ||
        (encrypt ? size > CHUNK_BYTES : (size < (jint) OVERHEAD || size > CHUNK_BYTES + (jint) OVERHEAD))) {
        fail(env, "java/lang/IllegalArgumentException", "Invalid backup frame");
        return JNI_FALSE;
    }
    const jint out_size = size + (encrypt ? (jint) OVERHEAD : -(jint) OVERHEAD);
    if (length(env, output) < out_size) {
        fail(env, "java/lang/IllegalArgumentException", "Invalid backup buffer");
        return JNI_FALSE;
    }

    // Separate input/output regions are required by Secretstream. Never pin the
    // managed heap or put large, caller-sized buffers on a thread's stack.
    const size_t capacity = (size_t) size + out_size + ad_size;
    unsigned char *in = malloc(capacity);
    if (in == NULL) {
        fail(env, "java/lang/OutOfMemoryError", "Backup frame allocation failed");
        return JNI_FALSE;
    }
    unsigned char *out = in + size;
    unsigned char *ad = out + out_size;
    stream_state state;
    jboolean success = JNI_FALSE;
    (*env)->GetByteArrayRegion(env, state_bytes, 0, sizeof state, (jbyte *) &state);
    if ((*env)->ExceptionCheck(env)) goto cleanup;
    (*env)->GetByteArrayRegion(env, input, 0, size, (jbyte *) in);
    if ((*env)->ExceptionCheck(env)) goto cleanup;
    (*env)->GetByteArrayRegion(env, associated_data, 0, ad_size, (jbyte *) ad);
    if ((*env)->ExceptionCheck(env)) goto cleanup;

    const unsigned char expected = final ? crypto_secretstream_xchacha20poly1305_TAG_FINAL
                                         : crypto_secretstream_xchacha20poly1305_TAG_MESSAGE;
    unsigned long long written = 0;
    if (encrypt) {
        if (crypto_secretstream_xchacha20poly1305_push(
                &state, out, &written, in, size, ad, ad_size, expected) != 0) goto cleanup;
    } else {
        unsigned char tag;
        if (crypto_secretstream_xchacha20poly1305_pull(
                &state, out, &written, &tag, in, size, ad, ad_size) != 0 || tag != expected) goto cleanup;
    }
    if (written != (unsigned long long) out_size) goto cleanup;
    (*env)->SetByteArrayRegion(env, state_bytes, 0, sizeof state, (jbyte *) &state);
    if ((*env)->ExceptionCheck(env)) goto cleanup;
    (*env)->SetByteArrayRegion(env, output, 0, out_size, (jbyte *) out);
    success = !(*env)->ExceptionCheck(env);
cleanup:
    sodium_memzero(&state, sizeof state);
    sodium_memzero(in, capacity);
    free(in);
    return success;
}
