#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

#include "cscode_wamr.h"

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

/* --- WAMR-2.4.6 Sandboxed Extension Runtime JNI Bridge --- */

static char *dup_jstring_utf8(JNIEnv *env, jstring s) {
    if (s == NULL) return NULL;
    const char *chars = (*env)->GetStringUTFChars(env, s, NULL);
    if (chars == NULL) return NULL;
    size_t len = strlen(chars);
    char *copy = (char *)malloc(len + 1u);
    if (copy != NULL) memcpy(copy, chars, len + 1u);
    (*env)->ReleaseStringUTFChars(env, s, chars);
    return copy;
}

JNIEXPORT jboolean JNICALL
Java_dev_cscode_core_WamrRuntimeBridge_nativeIsAvailable(JNIEnv *env, jobject thiz) {
    (void)env; (void)thiz;
    return cscode_wamr_is_available() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_dev_cscode_core_WamrRuntimeBridge_nativeCallApiVersion(
    JNIEnv *env, jobject thiz,
    jstring extId, jbyteArray wasmBytes,
    jint maxMemoryPages, jint instructionLimit, jint timeoutMs
) {
    (void)thiz;
    if (extId == NULL || wasmBytes == NULL) return (*env)->NewStringUTF(env, "ERR\tinvalid args");
    char *id = dup_jstring_utf8(env, extId);
    jsize wn = (*env)->GetArrayLength(env, wasmBytes);
    jbyte *wp = (*env)->GetByteArrayElements(env, wasmBytes, NULL);
    if (id == NULL || wp == NULL || wn <= 0) {
        free(id);
        if (wp != NULL) (*env)->ReleaseByteArrayElements(env, wasmBytes, wp, JNI_ABORT);
        return (*env)->NewStringUTF(env, "ERR\tempty wasm module");
    }
    int32_t value = 0;
    char err[256];
    memset(err, 0, sizeof(err));
    int rc = cscode_wamr_call_i32(
        id, (const uint8_t *)wp, (size_t)wn, "ext_api_version",
        maxMemoryPages > 0 ? (uint32_t)maxMemoryPages : 128u,
        (int32_t)instructionLimit,
        timeoutMs > 0 ? (uint32_t)timeoutMs : 2500u,
        &value, err, sizeof(err)
    );
    (*env)->ReleaseByteArrayElements(env, wasmBytes, wp, JNI_ABORT);
    free(id);
    char resp[320];
    if (rc == CSCODE_WAMR_OK) {
        snprintf(resp, sizeof(resp), "OK\t%d", value);
    } else {
        snprintf(resp, sizeof(resp), "ERR\t%d\t%s", rc, err[0] != '\0' ? err : "WAMR call failed");
    }
    return (*env)->NewStringUTF(env, resp);
}

static jbyteArray make_byte_response(JNIEnv *env, const char *prefix, const uint8_t *payload, size_t payload_len) {
    size_t prefix_len = strlen(prefix);
    size_t total = prefix_len + payload_len;
    jbyteArray arr = (*env)->NewByteArray(env, (jsize)total);
    if (arr == NULL) return NULL;
    if (prefix_len > 0) {
        (*env)->SetByteArrayRegion(env, arr, 0, (jsize)prefix_len, (const jbyte *)prefix);
    }
    if (payload_len > 0 && payload != NULL) {
        (*env)->SetByteArrayRegion(env, arr, (jsize)prefix_len, (jsize)payload_len, (const jbyte *)payload);
    }
    return arr;
}

static jbyteArray make_cstr_response(JNIEnv *env, const char *msg) {
    return make_byte_response(env, "", (const uint8_t *)msg, strlen(msg));
}

JNIEXPORT jbyteArray JNICALL
Java_dev_cscode_core_WamrRuntimeBridge_nativeCallDocFn(
    JNIEnv *env, jobject thiz,
    jstring extId, jbyteArray wasmBytes, jstring funcName,
    jbyteArray inputBytes,
    jint maxMemoryPages, jint instructionLimit, jint timeoutMs
) {
    (void)thiz;
    if (extId == NULL || wasmBytes == NULL || funcName == NULL) {
        return make_cstr_response(env, "ERR\t-11\tinvalid arguments");
    }
    char *id = dup_jstring_utf8(env, extId);
    char *fn = dup_jstring_utf8(env, funcName);
    jsize wn = (*env)->GetArrayLength(env, wasmBytes);
    jbyte *wp = (*env)->GetByteArrayElements(env, wasmBytes, NULL);
    jsize in_n = inputBytes != NULL ? (*env)->GetArrayLength(env, inputBytes) : 0;
    jbyte *in_p = (inputBytes != NULL && in_n > 0) ? (*env)->GetByteArrayElements(env, inputBytes, NULL) : NULL;

    /* Right-sized dynamic output buffer capped at 2 MiB (avoids flat 2 MiB alloc for tiny docs). */
    size_t out_cap = (size_t)(in_n > 0 ? in_n : 0) * 4u + 16384u;
    if (out_cap < 32768u) out_cap = 32768u;
    if (out_cap > 2u * 1024u * 1024u) out_cap = 2u * 1024u * 1024u;

    uint8_t *out = (uint8_t *)malloc(out_cap);
    if (id == NULL || fn == NULL || wp == NULL || wn <= 0 || out == NULL) {
        free(id); free(fn); free(out);
        if (wp != NULL) (*env)->ReleaseByteArrayElements(env, wasmBytes, wp, JNI_ABORT);
        if (in_p != NULL) (*env)->ReleaseByteArrayElements(env, inputBytes, in_p, JNI_ABORT);
        return make_cstr_response(env, "ERR\t-15\thost allocation failure");
    }

    size_t written = 0;
    int32_t plugin_rc = 0;
    char err[256];
    memset(err, 0, sizeof(err));
    int rc = cscode_wamr_call_doc_fn(
        id, (const uint8_t *)wp, (size_t)wn, fn,
        (const uint8_t *)in_p, (size_t)(in_n > 0 ? in_n : 0),
        maxMemoryPages > 0 ? (uint32_t)maxMemoryPages : 128u,
        (int32_t)instructionLimit,
        timeoutMs > 0 ? (uint32_t)timeoutMs : 2500u,
        out, out_cap, &written, &plugin_rc, err, sizeof(err)
    );

    if (in_p != NULL) (*env)->ReleaseByteArrayElements(env, inputBytes, in_p, JNI_ABORT);
    (*env)->ReleaseByteArrayElements(env, wasmBytes, wp, JNI_ABORT);
    free(id);
    free(fn);

    jbyteArray res;
    if (rc != CSCODE_WAMR_OK) {
        char resp[320];
        snprintf(resp, sizeof(resp), "ERR\t%d\t%s", rc, err[0] != '\0' ? err : "WAMR execution error");
        res = make_cstr_response(env, resp);
    } else if (plugin_rc < 0) {
        char resp[96];
        snprintf(resp, sizeof(resp), "PLUGIN_ERR\t%d", plugin_rc);
        res = make_cstr_response(env, resp);
    } else {
        /* Raw bytes returned via jbyteArray so invalid UTF-8 from a plugin cannot abort JNI. */
        res = make_byte_response(env, "OK\t", out, written);
    }
    free(out);
    return res;
}

JNIEXPORT void JNICALL
Java_dev_cscode_core_WamrRuntimeBridge_nativeEvict(JNIEnv *env, jobject thiz, jstring extId) {
    (void)thiz;
    char *id = dup_jstring_utf8(env, extId);
    if (id != NULL) {
        cscode_wamr_evict(id);
        free(id);
    }
}

JNIEXPORT void JNICALL
Java_dev_cscode_core_WamrRuntimeBridge_nativeEvictAll(JNIEnv *env, jobject thiz) {
    (void)env; (void)thiz;
    cscode_wamr_evict_all();
}
