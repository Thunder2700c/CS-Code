#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

#if defined(CSCODE_HAS_BLOOD_CORE) && CSCODE_HAS_BLOOD_CORE
#include "cscode_core.h"
#endif

#define CS_DIAG_BUF_CAP    8192u
#define CS_SEARCH_BUF_CAP  65536u
#define CS_MAX_EOL_CAP     (4u * 1024u * 1024u)

#define CS_ERR_UNAVAILABLE (-100)
#define CS_ERR_ALLOC       (-101)

#if defined(CSCODE_HAS_BLOOD_CORE) && CSCODE_HAS_BLOOD_CORE
static jstring new_utf8_string(JNIEnv *env, const uint8_t *buf, int32_t len) {
    if (len <= 0 || buf == NULL) {
        return (*env)->NewStringUTF(env, "");
    }
    char *tmp = (char *)malloc((size_t)len + 1u);
    if (tmp == NULL) {
        return (*env)->NewStringUTF(env, "");
    }
    memcpy(tmp, buf, (size_t)len);
    tmp[len] = '\0';
    jstring result = (*env)->NewStringUTF(env, tmp);
    free(tmp);
    return result;
}

static jbyteArray bytes_copy_of(JNIEnv *env, const uint8_t *buf, int32_t len) {
    if (len < 0) len = 0;
    jbyteArray out = (*env)->NewByteArray(env, len);
    if (out != NULL && len > 0 && buf != NULL) {
        (*env)->SetByteArrayRegion(env, out, 0, len, (const jbyte *)buf);
    }
    return out;
}
#endif

JNIEXPORT jboolean JNICALL
Java_dev_cscode_core_NativeEditorCoreDriver_nativeIsLinked(JNIEnv *env, jobject thiz) {
    (void)env;
    (void)thiz;
#if defined(CSCODE_HAS_BLOOD_CORE) && CSCODE_HAS_BLOOD_CORE
    return JNI_TRUE;
#else
    return JNI_FALSE;
#endif
}

JNIEXPORT jint JNICALL
Java_dev_cscode_core_NativeEditorCoreDriver_nativeClassifyPath(
    JNIEnv *env, jobject thiz, jbyteArray pathUtf8
) {
    (void)thiz;
#if defined(CSCODE_HAS_BLOOD_CORE) && CSCODE_HAS_BLOOD_CORE
    if (pathUtf8 == NULL) return 0;
    jsize n = (*env)->GetArrayLength(env, pathUtf8);
    jbyte *ptr = (*env)->GetByteArrayElements(env, pathUtf8, NULL);
    if (ptr == NULL) return CS_ERR_ALLOC;
    blood_thread_enter();
    int32_t rc = cscode_classify_path((const uint8_t *)ptr, (size_t)n);
    blood_thread_leave();
    (*env)->ReleaseByteArrayElements(env, pathUtf8, ptr, JNI_ABORT);
    return rc;
#else
    (void)env;
    (void)pathUtf8;
    return CS_ERR_UNAVAILABLE;
#endif
}

JNIEXPORT jstring JNICALL
Java_dev_cscode_core_NativeEditorCoreDriver_nativeValidateJson(
    JNIEnv *env, jobject thiz, jbyteArray jsonBytes
) {
    (void)thiz;
#if defined(CSCODE_HAS_BLOOD_CORE) && CSCODE_HAS_BLOOD_CORE
    if (jsonBytes == NULL) return (*env)->NewStringUTF(env, "ERR\t1\t1\tempty input");
    jsize n = (*env)->GetArrayLength(env, jsonBytes);
    jbyte *ptr = (*env)->GetByteArrayElements(env, jsonBytes, NULL);
    if (ptr == NULL) return (*env)->NewStringUTF(env, "ERR\t1\t1\talloc failure");
    uint8_t *out = (uint8_t *)malloc(CS_DIAG_BUF_CAP);
    if (out == NULL) {
        (*env)->ReleaseByteArrayElements(env, jsonBytes, ptr, JNI_ABORT);
        return (*env)->NewStringUTF(env, "ERR\t1\t1\talloc failure");
    }
    blood_thread_enter();
    int32_t written = cscode_validate_json(
        (const uint8_t *)ptr, (size_t)n, out, CS_DIAG_BUF_CAP
    );
    blood_thread_leave();
    (*env)->ReleaseByteArrayElements(env, jsonBytes, ptr, JNI_ABORT);
    jstring res = (written >= 0)
        ? new_utf8_string(env, out, written)
        : (*env)->NewStringUTF(env, "ERR\t1\t1\tdiagnostic buffer overflow");
    free(out);
    return res;
#else
    (void)jsonBytes;
    return (*env)->NewStringUTF(env, "UNAVAILABLE");
#endif
}

JNIEXPORT jbyteArray JNICALL
Java_dev_cscode_core_NativeEditorCoreDriver_nativeFormatJson(
    JNIEnv *env, jobject thiz, jbyteArray jsonBytes
) {
    (void)thiz;
#if defined(CSCODE_HAS_BLOOD_CORE) && CSCODE_HAS_BLOOD_CORE
    if (jsonBytes == NULL) return NULL;
    jsize n = (*env)->GetArrayLength(env, jsonBytes);
    if (n < 0 || (size_t)n > CS_MAX_EOL_CAP / 4u) return NULL;
    size_t cap = (size_t)n * 4u + 1024u;
    jbyte *ptr = (*env)->GetByteArrayElements(env, jsonBytes, NULL);
    uint8_t *out = (uint8_t *)malloc(cap);
    if (ptr == NULL || out == NULL) {
        if (ptr != NULL) (*env)->ReleaseByteArrayElements(env, jsonBytes, ptr, JNI_ABORT);
        free(out);
        return NULL;
    }
    blood_thread_enter();
    int32_t written = cscode_format_json((const uint8_t *)ptr, (size_t)n, out, cap);
    blood_thread_leave();
    (*env)->ReleaseByteArrayElements(env, jsonBytes, ptr, JNI_ABORT);
    jbyteArray res = (written >= 0) ? bytes_copy_of(env, out, written) : NULL;
    free(out);
    return res;
#else
    (void)env;
    (void)jsonBytes;
    return NULL;
#endif
}

JNIEXPORT jint JNICALL
Java_dev_cscode_core_NativeEditorCoreDriver_nativeAtomicWrite(
    JNIEnv *env, jobject thiz, jbyteArray pathUtf8, jbyteArray content, jboolean durable
) {
    (void)thiz;
#if defined(CSCODE_HAS_BLOOD_CORE) && CSCODE_HAS_BLOOD_CORE
    if (pathUtf8 == NULL || content == NULL) return -1;
    jsize pn = (*env)->GetArrayLength(env, pathUtf8);
    jsize cn = (*env)->GetArrayLength(env, content);
    jbyte *pp = (*env)->GetByteArrayElements(env, pathUtf8, NULL);
    jbyte *cp = (*env)->GetByteArrayElements(env, content, NULL);
    if (pp == NULL || cp == NULL) {
        if (pp != NULL) (*env)->ReleaseByteArrayElements(env, pathUtf8, pp, JNI_ABORT);
        if (cp != NULL) (*env)->ReleaseByteArrayElements(env, content, cp, JNI_ABORT);
        return CS_ERR_ALLOC;
    }
    blood_thread_enter();
    int32_t rc = cscode_atomic_write(
        (const uint8_t *)pp, (size_t)pn,
        (const uint8_t *)cp, (size_t)cn,
        durable == JNI_TRUE ? 1 : 0
    );
    blood_thread_leave();
    (*env)->ReleaseByteArrayElements(env, pathUtf8, pp, JNI_ABORT);
    (*env)->ReleaseByteArrayElements(env, content, cp, JNI_ABORT);
    return rc;
#else
    (void)env; (void)pathUtf8; (void)content; (void)durable;
    return CS_ERR_UNAVAILABLE;
#endif
}

JNIEXPORT jbyteArray JNICALL
Java_dev_cscode_core_NativeEditorCoreDriver_nativeConvertEol(
    JNIEnv *env, jobject thiz, jbyteArray content, jboolean targetCrlf
) {
    (void)thiz;
#if defined(CSCODE_HAS_BLOOD_CORE) && CSCODE_HAS_BLOOD_CORE
    if (content == NULL) return bytes_copy_of(env, NULL, 0);
    jsize n = (*env)->GetArrayLength(env, content);
    if (n < 0 || (size_t)n > CS_MAX_EOL_CAP / 2u) return NULL;
    size_t cap = (size_t)n * 2u + 16u;
    jbyte *ptr = (*env)->GetByteArrayElements(env, content, NULL);
    uint8_t *out = (uint8_t *)malloc(cap);
    if (ptr == NULL || out == NULL) {
        if (ptr != NULL) (*env)->ReleaseByteArrayElements(env, content, ptr, JNI_ABORT);
        free(out);
        return NULL;
    }
    blood_thread_enter();
    int32_t written = cscode_convert_eol(
        (const uint8_t *)ptr, (size_t)n, targetCrlf == JNI_TRUE ? 1 : 0, out, cap
    );
    blood_thread_leave();
    (*env)->ReleaseByteArrayElements(env, content, ptr, JNI_ABORT);
    jbyteArray res = (written >= 0) ? bytes_copy_of(env, out, written) : NULL;
    free(out);
    return res;
#else
    (void)env;
    (void)targetCrlf;
    return content;
#endif
}

JNIEXPORT jlongArray JNICALL
Java_dev_cscode_core_NativeEditorCoreDriver_nativeBracketMatch(
    JNIEnv *env, jobject thiz, jbyteArray content, jlong cursor
) {
    (void)thiz;
    jlong pair[2] = { -1, -1 };
#if defined(CSCODE_HAS_BLOOD_CORE) && CSCODE_HAS_BLOOD_CORE
    if (content != NULL && cursor >= 0) {
        jsize n = (*env)->GetArrayLength(env, content);
        jbyte *ptr = (*env)->GetByteArrayElements(env, content, NULL);
        if (ptr != NULL) {
            uint64_t o = 0, c = 0;
            blood_thread_enter();
            int32_t found = cscode_bracket_match(
                (const uint8_t *)ptr, (size_t)n, (uint64_t)cursor, &o, &c
            );
            blood_thread_leave();
            (*env)->ReleaseByteArrayElements(env, content, ptr, JNI_ABORT);
            if (found == 1) {
                pair[0] = (jlong)o;
                pair[1] = (jlong)c;
            }
        }
    }
#else
    (void)content; (void)cursor;
#endif
    jlongArray out = (*env)->NewLongArray(env, 2);
    if (out != NULL) {
        (*env)->SetLongArrayRegion(env, out, 0, 2, pair);
    }
    return out;
}

JNIEXPORT jstring JNICALL
Java_dev_cscode_core_NativeEditorCoreDriver_nativeSearchPage(
    JNIEnv *env, jobject thiz,
    jbyteArray rootUtf8, jbyteArray queryUtf8,
    jlong offset, jlong limit,
    jboolean includeHidden, jboolean respectGitignore,
    jboolean caseSensitive, jboolean isRegex
) {
    (void)thiz;
#if defined(CSCODE_HAS_BLOOD_CORE) && CSCODE_HAS_BLOOD_CORE
    if (rootUtf8 == NULL || queryUtf8 == NULL) return (*env)->NewStringUTF(env, "TOTAL\t0\tCOUNT\t0\n");
    jsize rn = (*env)->GetArrayLength(env, rootUtf8);
    jsize qn = (*env)->GetArrayLength(env, queryUtf8);
    jbyte *rp = (*env)->GetByteArrayElements(env, rootUtf8, NULL);
    jbyte *qp = (*env)->GetByteArrayElements(env, queryUtf8, NULL);
    uint8_t *out = (uint8_t *)malloc(CS_SEARCH_BUF_CAP);
    if (rp == NULL || qp == NULL || out == NULL) {
        if (rp != NULL) (*env)->ReleaseByteArrayElements(env, rootUtf8, rp, JNI_ABORT);
        if (qp != NULL) (*env)->ReleaseByteArrayElements(env, queryUtf8, qp, JNI_ABORT);
        free(out);
        return (*env)->NewStringUTF(env, "ERR\talloc failure");
    }
    blood_thread_enter();
    int32_t written = cscode_search_page(
        (const uint8_t *)rp, (size_t)rn,
        (const uint8_t *)qp, (size_t)qn,
        offset < 0 ? 0u : (uint64_t)offset,
        limit <= 0 ? 50u : (uint64_t)limit,
        includeHidden == JNI_TRUE ? 1 : 0,
        respectGitignore == JNI_TRUE ? 1 : 0,
        caseSensitive == JNI_TRUE ? 1 : 0,
        isRegex == JNI_TRUE ? 1 : 0,
        out, CS_SEARCH_BUF_CAP
    );
    blood_thread_leave();
    (*env)->ReleaseByteArrayElements(env, rootUtf8, rp, JNI_ABORT);
    (*env)->ReleaseByteArrayElements(env, queryUtf8, qp, JNI_ABORT);
    jstring res;
    if (written >= 0) {
        res = new_utf8_string(env, out, written);
    } else if (written == -6 && out[0] == 'E') {
        out[CS_SEARCH_BUF_CAP - 1u] = '\0';
        res = (*env)->NewStringUTF(env, (const char *)out);
    } else {
        res = (*env)->NewStringUTF(env, "ERR\tsearch buffer overflow");
    }
    free(out);
    return res;
#else
    (void)rootUtf8; (void)queryUtf8; (void)offset; (void)limit;
    (void)includeHidden; (void)respectGitignore; (void)caseSensitive; (void)isRegex;
    return (*env)->NewStringUTF(env, "UNAVAILABLE");
#endif
}

JNIEXPORT jstring JNICALL
Java_dev_cscode_core_NativeEditorCoreDriver_nativeValidateManifest(
    JNIEnv *env, jobject thiz, jbyteArray manifestBytes
) {
    (void)thiz;
#if defined(CSCODE_HAS_BLOOD_CORE) && CSCODE_HAS_BLOOD_CORE
    if (manifestBytes == NULL) return (*env)->NewStringUTF(env, "ERR\tempty manifest");
    jsize n = (*env)->GetArrayLength(env, manifestBytes);
    jbyte *ptr = (*env)->GetByteArrayElements(env, manifestBytes, NULL);
    uint8_t *out = (uint8_t *)malloc(CS_DIAG_BUF_CAP);
    if (ptr == NULL || out == NULL) {
        if (ptr != NULL) (*env)->ReleaseByteArrayElements(env, manifestBytes, ptr, JNI_ABORT);
        free(out);
        return (*env)->NewStringUTF(env, "ERR\talloc failure");
    }
    memset(out, 0, CS_DIAG_BUF_CAP);
    blood_thread_enter();
    int32_t rc = cscode_validate_manifest(
        (const uint8_t *)ptr, (size_t)n, out, CS_DIAG_BUF_CAP
    );
    blood_thread_leave();
    (*env)->ReleaseByteArrayElements(env, manifestBytes, ptr, JNI_ABORT);
    jstring res = (rc >= 0)
        ? new_utf8_string(env, out, rc)
        : (*env)->NewStringUTF(env, (const char *)out);
    free(out);
    return res;
#else
    (void)manifestBytes;
    return (*env)->NewStringUTF(env, "UNAVAILABLE");
#endif
}

JNIEXPORT jstring JNICALL
Java_dev_cscode_core_NativeEditorCoreDriver_nativeValidateCsextBytes(
    JNIEnv *env, jobject thiz, jbyteArray zipBytes
) {
    (void)thiz;
#if defined(CSCODE_HAS_BLOOD_CORE) && CSCODE_HAS_BLOOD_CORE
    if (zipBytes == NULL) return (*env)->NewStringUTF(env, "ERR\tempty package");
    jsize n = (*env)->GetArrayLength(env, zipBytes);
    jbyte *ptr = (*env)->GetByteArrayElements(env, zipBytes, NULL);
    uint8_t *out = (uint8_t *)malloc(CS_DIAG_BUF_CAP);
    if (ptr == NULL || out == NULL) {
        if (ptr != NULL) (*env)->ReleaseByteArrayElements(env, zipBytes, ptr, JNI_ABORT);
        free(out);
        return (*env)->NewStringUTF(env, "ERR\talloc failure");
    }
    memset(out, 0, CS_DIAG_BUF_CAP);
    blood_thread_enter();
    int32_t rc = cscode_validate_csext_bytes(
        (const uint8_t *)ptr, (size_t)n, out, CS_DIAG_BUF_CAP
    );
    blood_thread_leave();
    (*env)->ReleaseByteArrayElements(env, zipBytes, ptr, JNI_ABORT);
    jstring res = (rc >= 0)
        ? new_utf8_string(env, out, rc)
        : (*env)->NewStringUTF(env, (const char *)out);
    free(out);
    return res;
#else
    (void)zipBytes;
    return (*env)->NewStringUTF(env, "UNAVAILABLE");
#endif
}

JNIEXPORT jstring JNICALL
Java_dev_cscode_core_NativeEditorCoreDriver_nativeValidateCsextFile(
    JNIEnv *env, jobject thiz, jbyteArray pathUtf8
) {
    (void)thiz;
#if defined(CSCODE_HAS_BLOOD_CORE) && CSCODE_HAS_BLOOD_CORE
    if (pathUtf8 == NULL) return (*env)->NewStringUTF(env, "ERR\tempty path");
    jsize n = (*env)->GetArrayLength(env, pathUtf8);
    jbyte *ptr = (*env)->GetByteArrayElements(env, pathUtf8, NULL);
    uint8_t *out = (uint8_t *)malloc(CS_DIAG_BUF_CAP);
    if (ptr == NULL || out == NULL) {
        if (ptr != NULL) (*env)->ReleaseByteArrayElements(env, pathUtf8, ptr, JNI_ABORT);
        free(out);
        return (*env)->NewStringUTF(env, "ERR\talloc failure");
    }
    memset(out, 0, CS_DIAG_BUF_CAP);
    blood_thread_enter();
    int32_t rc = cscode_validate_csext_file(
        (const uint8_t *)ptr, (size_t)n, out, CS_DIAG_BUF_CAP
    );
    blood_thread_leave();
    (*env)->ReleaseByteArrayElements(env, pathUtf8, ptr, JNI_ABORT);
    jstring res = (rc >= 0)
        ? new_utf8_string(env, out, rc)
        : (*env)->NewStringUTF(env, (const char *)out);
    free(out);
    return res;
#else
    (void)pathUtf8;
    return (*env)->NewStringUTF(env, "UNAVAILABLE");
#endif
}
