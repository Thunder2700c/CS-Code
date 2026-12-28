#ifndef CSCODE_WAMR_H
#define CSCODE_WAMR_H

#include <stdint.h>
#include <stddef.h>

#ifdef __cplusplus
extern "C" {
#endif

#define CSCODE_WAMR_OK              0
#define CSCODE_WAMR_UNAVAILABLE  (-10)
#define CSCODE_WAMR_ERR_ARG      (-11)
#define CSCODE_WAMR_ERR_INIT     (-12)
#define CSCODE_WAMR_ERR_LOAD     (-13)
#define CSCODE_WAMR_ERR_SYMBOL   (-14)
#define CSCODE_WAMR_ERR_ALLOC    (-15)
#define CSCODE_WAMR_ERR_TRAP     (-16)
#define CSCODE_WAMR_ERR_TIMEOUT  (-17)
#define CSCODE_WAMR_ERR_BUF      (-18)

/** Returns 1 if compiled with real WAMR-2.4.6 support, 0 otherwise. */
int cscode_wamr_is_available(void);

/**
 * Calls a 0-arg `() -> i32` function (such as `ext_api_version`) inside the sandboxed WAMR runtime.
 * `max_memory_pages` is clamped to [17, 512].
 * `instruction_limit` > 0 enables WAMR instruction metering budget.
 */
int cscode_wamr_call_i32(
    const char *ext_id,
    const uint8_t *wasm_bytes,
    size_t wasm_len,
    const char *func_name,
    uint32_t max_memory_pages,
    int32_t instruction_limit,
    uint32_t timeout_ms,
    int32_t *out_value,
    char *err_buf,
    size_t err_cap
);

/**
 * Calls a document handler `(in_ptr, in_len, out_ptr, out_len) -> i32` matching Blood's
 * `[u8], mut [u8] -> i32` WASM32 ABI. Handles `blood_alloc`/`blood_free` and retries once
 * if the plugin returns `-3` (output buffer too small) within `out_cap`.
 * Returns `CSCODE_WAMR_OK` (with `*out_plugin_rc` set to plugin return code; bytes copied when >= 0)
 * or a negative `CSCODE_WAMR_ERR_*` code with `err_buf` populated.
 */
int cscode_wamr_call_doc_fn(
    const char *ext_id,
    const uint8_t *wasm_bytes,
    size_t wasm_len,
    const char *func_name,
    const uint8_t *input_bytes,
    size_t input_len,
    uint32_t max_memory_pages,
    int32_t instruction_limit,
    uint32_t timeout_ms,
    uint8_t *out_buf,
    size_t out_cap,
    size_t *out_written,
    int32_t *out_plugin_rc,
    char *err_buf,
    size_t err_cap
);

/** Evicts and destroys any cached WAMR instance for `ext_id`. */
void cscode_wamr_evict(const char *ext_id);

/** Evicts and destroys all cached WAMR instances (e.g., onTrimMemory). */
void cscode_wamr_evict_all(void);

#ifdef __cplusplus
}
#endif

#endif /* CSCODE_WAMR_H */
