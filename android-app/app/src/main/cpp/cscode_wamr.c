#include "cscode_wamr.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#if defined(CSCODE_HAS_WAMR) && CSCODE_HAS_WAMR

#include <pthread.h>
#include <time.h>
#include "wasm_export.h"

#define WAMR_LRU_SLOTS         2
#define WAMR_MAX_EXT_ID_LEN    96
#define WAMR_DEFAULT_STACK     (64u * 1024u)
#define WAMR_HOST_HEAP         (256u * 1024u)
#define WAMR_MIN_PAGES         17u
#define WAMR_MAX_PAGES_CAP     512u
#define WAMR_MAX_DOC_OUT_CAP   (4u * 1024u * 1024u)
#define WAMR_PLUGIN_BUF_SMALL  (-3)

typedef struct {
    int in_use;
    char ext_id[WAMR_MAX_EXT_ID_LEN];
    uint64_t wasm_hash;
    size_t wasm_len;
    uint32_t max_pages;
    uint64_t last_used;
    uint8_t *wasm_copy;
    wasm_module_t module;
    wasm_module_inst_t inst;
    wasm_exec_env_t exec_env;
    wasm_function_inst_t fn_alloc;
    wasm_function_inst_t fn_free;
} WamrSlot;

typedef struct {
    pthread_mutex_t mu;
    pthread_cond_t cv;
    int done;
    int fired;
    uint32_t timeout_ms;
    wasm_module_inst_t inst;
} WatchdogCtx;

static pthread_mutex_t g_wamr_mu = PTHREAD_MUTEX_INITIALIZER;
static int g_wamr_inited = 0;
static uint64_t g_lru_clock = 0;
static WamrSlot g_slots[WAMR_LRU_SLOTS];

static void set_err(char *err_buf, size_t err_cap, const char *msg) {
    if (err_buf == NULL || err_cap == 0) return;
    snprintf(err_buf, err_cap, "%s", msg != NULL ? msg : "unknown error");
}

static uint64_t fnv1a_64(const uint8_t *data, size_t len) {
    uint64_t h = 14695981039346656037ull;
    for (size_t i = 0; i < len; i++) {
        h ^= (uint64_t)data[i];
        h *= 1099511628211ull;
    }
    return h;
}

static uint32_t clamp_pages(uint32_t pages) {
    if (pages < WAMR_MIN_PAGES) return WAMR_MIN_PAGES;
    if (pages > WAMR_MAX_PAGES_CAP) return WAMR_MAX_PAGES_CAP;
    return pages;
}

static void destroy_slot(WamrSlot *slot) {
    if (!slot->in_use) return;
    if (slot->exec_env != NULL) {
        wasm_runtime_destroy_exec_env(slot->exec_env);
        slot->exec_env = NULL;
    }
    if (slot->inst != NULL) {
        wasm_runtime_deinstantiate(slot->inst);
        slot->inst = NULL;
    }
    if (slot->module != NULL) {
        wasm_runtime_unload(slot->module);
        slot->module = NULL;
    }
    free(slot->wasm_copy);
    memset(slot, 0, sizeof(*slot));
}

static int ensure_runtime_locked(char *err_buf, size_t err_cap) {
    if (g_wamr_inited) return 1;
    if (!wasm_runtime_init()) {
        set_err(err_buf, err_cap, "WAMR runtime initialization failed");
        return 0;
    }
    g_wamr_inited = 1;
    return 1;
}

static int ensure_thread_env(int *did_init) {
    *did_init = 0;
    if (wasm_runtime_thread_env_inited()) return 1;
    if (!wasm_runtime_init_thread_env()) return 0;
    *did_init = 1;
    return 1;
}

static void cleanup_thread_env(int did_init) {
    if (did_init) wasm_runtime_destroy_thread_env();
}

static void *watchdog_thread(void *arg) {
    WatchdogCtx *wd = (WatchdogCtx *)arg;
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    ts.tv_sec += (time_t)(wd->timeout_ms / 1000u);
    ts.tv_nsec += (long)((wd->timeout_ms % 1000u) * 1000000u);
    if (ts.tv_nsec >= 1000000000L) {
        ts.tv_sec += 1;
        ts.tv_nsec -= 1000000000L;
    }
    pthread_mutex_lock(&wd->mu);
    while (!wd->done) {
        int rc = pthread_cond_timedwait(&wd->cv, &wd->mu, &ts);
        if (rc != 0) break;
    }
    if (!wd->done) {
        wd->fired = 1;
        wasm_runtime_terminate(wd->inst);
    }
    pthread_mutex_unlock(&wd->mu);
    return NULL;
}

static int run_with_watchdog(
    wasm_module_inst_t inst,
    wasm_exec_env_t exec_env,
    wasm_function_inst_t fn,
    uint32_t argc,
    uint32_t *argv,
    int32_t instruction_limit,
    uint32_t timeout_ms,
    int *timed_out,
    char *err_buf,
    size_t err_cap
) {
    *timed_out = 0;
    if (instruction_limit > 0) {
        wasm_runtime_set_instruction_count_limit(exec_env, (int)instruction_limit);
    } else {
        wasm_runtime_set_instruction_count_limit(exec_env, -1);
    }

    int use_wd = timeout_ms > 0;
    WatchdogCtx wd;
    pthread_t wd_tid;
    int wd_started = 0;
    if (use_wd) {
        memset(&wd, 0, sizeof(wd));
        pthread_condattr_t cattr;
        pthread_mutex_init(&wd.mu, NULL);
        pthread_condattr_init(&cattr);
        pthread_condattr_setclock(&cattr, CLOCK_MONOTONIC);
        pthread_cond_init(&wd.cv, &cattr);
        pthread_condattr_destroy(&cattr);
        wd.timeout_ms = timeout_ms;
        wd.inst = inst;
        if (pthread_create(&wd_tid, NULL, watchdog_thread, &wd) == 0) {
            wd_started = 1;
        } else {
            pthread_cond_destroy(&wd.cv);
            pthread_mutex_destroy(&wd.mu);
        }
    }

    bool ok = wasm_runtime_call_wasm(exec_env, fn, argc, argv);

    if (wd_started) {
        pthread_mutex_lock(&wd.mu);
        wd.done = 1;
        pthread_cond_signal(&wd.cv);
        pthread_mutex_unlock(&wd.mu);
        pthread_join(wd_tid, NULL);
        *timed_out = wd.fired;
        pthread_cond_destroy(&wd.cv);
        pthread_mutex_destroy(&wd.mu);
    }

    if (!ok) {
        const char *exc = wasm_runtime_get_exception(inst);
        if (*timed_out) {
            set_err(err_buf, err_cap, "extension execution timed out");
        } else {
            set_err(err_buf, err_cap, exc != NULL ? exc : "WASM trap");
        }
        return 0;
    }
    return 1;
}

static WamrSlot *acquire_slot_locked(
    const char *ext_id,
    const uint8_t *wasm_bytes,
    size_t wasm_len,
    uint32_t max_pages,
    char *err_buf,
    size_t err_cap
) {
    uint64_t hash = fnv1a_64(wasm_bytes, wasm_len);
    for (int i = 0; i < WAMR_LRU_SLOTS; i++) {
        WamrSlot *s = &g_slots[i];
        if (s->in_use &&
            strcmp(s->ext_id, ext_id) == 0 &&
            s->wasm_hash == hash &&
            s->wasm_len == wasm_len &&
            s->max_pages == max_pages) {
            s->last_used = ++g_lru_clock;
            return s;
        }
    }

    /* Pick free slot or evict least-recently-used slot. */
    int pick = 0;
    for (int i = 0; i < WAMR_LRU_SLOTS; i++) {
        if (!g_slots[i].in_use) {
            pick = i;
            break;
        }
        if (g_slots[i].last_used < g_slots[pick].last_used) {
            pick = i;
        }
    }
    WamrSlot *slot = &g_slots[pick];
    destroy_slot(slot);

    /* WAMR may patch bytecode in place; keep a private heap copy. */
    uint8_t *copy = (uint8_t *)malloc(wasm_len);
    if (copy == NULL) {
        set_err(err_buf, err_cap, "out of memory copying wasm bytes");
        return NULL;
    }
    memcpy(copy, wasm_bytes, wasm_len);

    char wamr_err[192];
    memset(wamr_err, 0, sizeof(wamr_err));
    wasm_module_t mod = wasm_runtime_load(copy, (uint32_t)wasm_len, wamr_err, sizeof(wamr_err));
    if (mod == NULL) {
        set_err(err_buf, err_cap, wamr_err[0] != '\0' ? wamr_err : "wasm_runtime_load failed");
        free(copy);
        return NULL;
    }

    struct InstantiationArgs2 *args = NULL;
    if (!wasm_runtime_instantiation_args_create(&args) || args == NULL) {
        set_err(err_buf, err_cap, "failed to allocate WAMR instantiation args");
        wasm_runtime_unload(mod);
        free(copy);
        return NULL;
    }
    wasm_runtime_instantiation_args_set_default_stack_size(args, WAMR_DEFAULT_STACK);
    wasm_runtime_instantiation_args_set_host_managed_heap_size(args, WAMR_HOST_HEAP);
    wasm_runtime_instantiation_args_set_max_memory_pages(args, max_pages);

    memset(wamr_err, 0, sizeof(wamr_err));
    wasm_module_inst_t inst = wasm_runtime_instantiate_ex2(mod, args, wamr_err, sizeof(wamr_err));
    wasm_runtime_instantiation_args_destroy(args);
    if (inst == NULL) {
        set_err(err_buf, err_cap, wamr_err[0] != '\0' ? wamr_err : "wasm_runtime_instantiate_ex2 failed");
        wasm_runtime_unload(mod);
        free(copy);
        return NULL;
    }

    wasm_exec_env_t exec_env = wasm_runtime_create_exec_env(inst, WAMR_DEFAULT_STACK);
    if (exec_env == NULL) {
        set_err(err_buf, err_cap, "wasm_runtime_create_exec_env failed");
        wasm_runtime_deinstantiate(inst);
        wasm_runtime_unload(mod);
        free(copy);
        return NULL;
    }

    /* Call optional Blood/LLVM static constructor once upon instantiation. */
    wasm_function_inst_t ctors = wasm_runtime_lookup_function(inst, "__wasm_call_ctors");
    if (ctors != NULL) {
        int timed_out = 0;
        if (!run_with_watchdog(inst, exec_env, ctors, 0, NULL, 500000, 1500, &timed_out, err_buf, err_cap)) {
            wasm_runtime_destroy_exec_env(exec_env);
            wasm_runtime_deinstantiate(inst);
            wasm_runtime_unload(mod);
            free(copy);
            return NULL;
        }
    }

    slot->in_use = 1;
    snprintf(slot->ext_id, sizeof(slot->ext_id), "%s", ext_id);
    slot->wasm_hash = hash;
    slot->wasm_len = wasm_len;
    slot->max_pages = max_pages;
    slot->last_used = ++g_lru_clock;
    slot->wasm_copy = copy;
    slot->module = mod;
    slot->inst = inst;
    slot->exec_env = exec_env;
    slot->fn_alloc = wasm_runtime_lookup_function(inst, "blood_alloc");
    slot->fn_free = wasm_runtime_lookup_function(inst, "blood_free");
    return slot;
}

static int guest_alloc(
    WamrSlot *slot,
    uint32_t size,
    uint32_t *out_ptr,
    int32_t instr_limit,
    uint32_t timeout_ms,
    int *timed_out,
    char *err_buf,
    size_t err_cap
) {
    *out_ptr = 0;
    if (size == 0) return 1;
    if (slot->fn_alloc == NULL) {
        set_err(err_buf, err_cap, "module missing required export: blood_alloc");
        return 0;
    }
    uint32_t argv[2] = { size, 16u };
    if (!run_with_watchdog(slot->inst, slot->exec_env, slot->fn_alloc, 2, argv, instr_limit, timeout_ms, timed_out, err_buf, err_cap)) {
        return 0;
    }
    if (argv[0] == 0) {
        set_err(err_buf, err_cap, "extension blood_alloc returned 0 (memory cap reached)");
        return 0;
    }
    if (!wasm_runtime_validate_app_addr(slot->inst, (uint64_t)argv[0], (uint64_t)size)) {
        set_err(err_buf, err_cap, "blood_alloc returned out-of-bounds guest pointer");
        return 0;
    }
    *out_ptr = argv[0];
    return 1;
}

static void guest_free(WamrSlot *slot, uint32_t ptr, uint32_t size) {
    if (ptr == 0 || size == 0 || slot->fn_free == NULL) return;
    uint32_t argv[2] = { ptr, size };
    wasm_runtime_set_instruction_count_limit(slot->exec_env, 200000);
    (void)wasm_runtime_call_wasm(slot->exec_env, slot->fn_free, 2, argv);
}

int cscode_wamr_is_available(void) {
    return 1;
}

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
) {
    if (ext_id == NULL || wasm_bytes == NULL || wasm_len == 0 || func_name == NULL || out_value == NULL) {
        set_err(err_buf, err_cap, "invalid arguments");
        return CSCODE_WAMR_ERR_ARG;
    }
    *out_value = 0;

    int did_thread_init = 0;
    pthread_mutex_lock(&g_wamr_mu);
    if (!ensure_runtime_locked(err_buf, err_cap)) {
        pthread_mutex_unlock(&g_wamr_mu);
        return CSCODE_WAMR_ERR_INIT;
    }
    if (!ensure_thread_env(&did_thread_init)) {
        pthread_mutex_unlock(&g_wamr_mu);
        set_err(err_buf, err_cap, "wasm_runtime_init_thread_env failed");
        return CSCODE_WAMR_ERR_INIT;
    }

    WamrSlot *slot = acquire_slot_locked(ext_id, wasm_bytes, wasm_len, clamp_pages(max_memory_pages), err_buf, err_cap);
    if (slot == NULL) {
        cleanup_thread_env(did_thread_init);
        pthread_mutex_unlock(&g_wamr_mu);
        return CSCODE_WAMR_ERR_LOAD;
    }

    wasm_function_inst_t fn = wasm_runtime_lookup_function(slot->inst, func_name);
    if (fn == NULL) {
        set_err(err_buf, err_cap, "exported function not found");
        cleanup_thread_env(did_thread_init);
        pthread_mutex_unlock(&g_wamr_mu);
        return CSCODE_WAMR_ERR_SYMBOL;
    }

    uint32_t argv[1] = { 0 };
    int timed_out = 0;
    if (!run_with_watchdog(slot->inst, slot->exec_env, fn, 0, argv, instruction_limit, timeout_ms, &timed_out, err_buf, err_cap)) {
        destroy_slot(slot);
        cleanup_thread_env(did_thread_init);
        pthread_mutex_unlock(&g_wamr_mu);
        return timed_out ? CSCODE_WAMR_ERR_TIMEOUT : CSCODE_WAMR_ERR_TRAP;
    }
    *out_value = (int32_t)argv[0];
    cleanup_thread_env(did_thread_init);
    pthread_mutex_unlock(&g_wamr_mu);
    return CSCODE_WAMR_OK;
}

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
) {
    if (ext_id == NULL || wasm_bytes == NULL || wasm_len == 0 || func_name == NULL ||
        out_buf == NULL || out_written == NULL || out_plugin_rc == NULL) {
        set_err(err_buf, err_cap, "invalid arguments");
        return CSCODE_WAMR_ERR_ARG;
    }
    if (input_len > WAMR_MAX_DOC_OUT_CAP || out_cap == 0) {
        set_err(err_buf, err_cap, "buffer size out of allowed bounds");
        return CSCODE_WAMR_ERR_BUF;
    }
    *out_written = 0;
    *out_plugin_rc = 0;

    int did_thread_init = 0;
    pthread_mutex_lock(&g_wamr_mu);
    if (!ensure_runtime_locked(err_buf, err_cap)) {
        pthread_mutex_unlock(&g_wamr_mu);
        return CSCODE_WAMR_ERR_INIT;
    }
    if (!ensure_thread_env(&did_thread_init)) {
        pthread_mutex_unlock(&g_wamr_mu);
        set_err(err_buf, err_cap, "wasm_runtime_init_thread_env failed");
        return CSCODE_WAMR_ERR_INIT;
    }

    WamrSlot *slot = acquire_slot_locked(ext_id, wasm_bytes, wasm_len, clamp_pages(max_memory_pages), err_buf, err_cap);
    if (slot == NULL) {
        cleanup_thread_env(did_thread_init);
        pthread_mutex_unlock(&g_wamr_mu);
        return CSCODE_WAMR_ERR_LOAD;
    }

    wasm_function_inst_t fn = wasm_runtime_lookup_function(slot->inst, func_name);
    if (fn == NULL) {
        set_err(err_buf, err_cap, "exported handler function not found");
        cleanup_thread_env(did_thread_init);
        pthread_mutex_unlock(&g_wamr_mu);
        return CSCODE_WAMR_ERR_SYMBOL;
    }

    uint32_t in_ptr = 0;
    int timed_out = 0;
    if (input_len > 0) {
        if (!guest_alloc(slot, (uint32_t)input_len, &in_ptr, instruction_limit, timeout_ms, &timed_out, err_buf, err_cap)) {
            destroy_slot(slot);
            cleanup_thread_env(did_thread_init);
            pthread_mutex_unlock(&g_wamr_mu);
            return timed_out ? CSCODE_WAMR_ERR_TIMEOUT : CSCODE_WAMR_ERR_ALLOC;
        }
        uint8_t *native_in = (uint8_t *)wasm_runtime_addr_app_to_native(slot->inst, (uint64_t)in_ptr);
        if (native_in == NULL) {
            destroy_slot(slot);
            cleanup_thread_env(did_thread_init);
            pthread_mutex_unlock(&g_wamr_mu);
            set_err(err_buf, err_cap, "failed to translate guest input address");
            return CSCODE_WAMR_ERR_ALLOC;
        }
        memcpy(native_in, input_bytes, input_len);
    }

    size_t max_allowed_out = out_cap < WAMR_MAX_DOC_OUT_CAP ? out_cap : WAMR_MAX_DOC_OUT_CAP;
    size_t try_out = input_len * 4u + 1024u;
    if (try_out < 4096u) try_out = 4096u;
    if (try_out > max_allowed_out) try_out = max_allowed_out;

    int rc = CSCODE_WAMR_OK;
    for (int attempt = 0; attempt < 2; attempt++) {
        uint32_t out_ptr = 0;
        if (!guest_alloc(slot, (uint32_t)try_out, &out_ptr, instruction_limit, timeout_ms, &timed_out, err_buf, err_cap)) {
            destroy_slot(slot);
            rc = timed_out ? CSCODE_WAMR_ERR_TIMEOUT : CSCODE_WAMR_ERR_ALLOC;
            goto finish;
        }
        uint32_t argv[4] = { in_ptr, (uint32_t)input_len, out_ptr, (uint32_t)try_out };
        if (!run_with_watchdog(slot->inst, slot->exec_env, fn, 4, argv, instruction_limit, timeout_ms, &timed_out, err_buf, err_cap)) {
            destroy_slot(slot);
            rc = timed_out ? CSCODE_WAMR_ERR_TIMEOUT : CSCODE_WAMR_ERR_TRAP;
            goto finish;
        }

        int32_t plugin_rc = (int32_t)argv[0];
        *out_plugin_rc = plugin_rc;
        if (plugin_rc == WAMR_PLUGIN_BUF_SMALL && attempt == 0 && try_out < max_allowed_out) {
            guest_free(slot, out_ptr, (uint32_t)try_out);
            try_out = try_out * 2u;
            if (try_out > max_allowed_out) try_out = max_allowed_out;
            continue;
        }
        if (plugin_rc >= 0) {
            if ((size_t)plugin_rc > try_out ||
                !wasm_runtime_validate_app_addr(slot->inst, (uint64_t)out_ptr, (uint64_t)plugin_rc)) {
                guest_free(slot, out_ptr, (uint32_t)try_out);
                set_err(err_buf, err_cap, "plugin returned invalid output length");
                rc = CSCODE_WAMR_ERR_TRAP;
                break;
            }
            if (plugin_rc > 0) {
                const uint8_t *native_out = (const uint8_t *)wasm_runtime_addr_app_to_native(slot->inst, (uint64_t)out_ptr);
                memcpy(out_buf, native_out, (size_t)plugin_rc);
            }
            *out_written = (size_t)plugin_rc;
        }
        guest_free(slot, out_ptr, (uint32_t)try_out);
        break;
    }

    if (slot->in_use && in_ptr != 0) {
        guest_free(slot, in_ptr, (uint32_t)input_len);
    }

finish:
    cleanup_thread_env(did_thread_init);
    pthread_mutex_unlock(&g_wamr_mu);
    return rc;
}

void cscode_wamr_evict(const char *ext_id) {
    if (ext_id == NULL) return;
    pthread_mutex_lock(&g_wamr_mu);
    for (int i = 0; i < WAMR_LRU_SLOTS; i++) {
        if (g_slots[i].in_use && strcmp(g_slots[i].ext_id, ext_id) == 0) {
            destroy_slot(&g_slots[i]);
        }
    }
    pthread_mutex_unlock(&g_wamr_mu);
}

void cscode_wamr_evict_all(void) {
    pthread_mutex_lock(&g_wamr_mu);
    for (int i = 0; i < WAMR_LRU_SLOTS; i++) {
        destroy_slot(&g_slots[i]);
    }
    pthread_mutex_unlock(&g_wamr_mu);
}

#else

int cscode_wamr_is_available(void) { return 0; }

int cscode_wamr_call_i32(
    const char *ext_id, const uint8_t *wasm_bytes, size_t wasm_len,
    const char *func_name, uint32_t max_memory_pages, int32_t instruction_limit,
    uint32_t timeout_ms, int32_t *out_value, char *err_buf, size_t err_cap
) {
    (void)ext_id; (void)wasm_bytes; (void)wasm_len; (void)func_name;
    (void)max_memory_pages; (void)instruction_limit; (void)timeout_ms; (void)out_value;
    if (err_buf != NULL && err_cap > 0) snprintf(err_buf, err_cap, "WAMR runtime not linked");
    return CSCODE_WAMR_UNAVAILABLE;
}

int cscode_wamr_call_doc_fn(
    const char *ext_id, const uint8_t *wasm_bytes, size_t wasm_len,
    const char *func_name, const uint8_t *input_bytes, size_t input_len,
    uint32_t max_memory_pages, int32_t instruction_limit, uint32_t timeout_ms,
    uint8_t *out_buf, size_t out_cap, size_t *out_written, int32_t *out_plugin_rc,
    char *err_buf, size_t err_cap
) {
    (void)ext_id; (void)wasm_bytes; (void)wasm_len; (void)func_name;
    (void)input_bytes; (void)input_len; (void)max_memory_pages; (void)instruction_limit;
    (void)timeout_ms; (void)out_buf; (void)out_cap; (void)out_written; (void)out_plugin_rc;
    if (err_buf != NULL && err_cap > 0) snprintf(err_buf, err_cap, "WAMR runtime not linked");
    return CSCODE_WAMR_UNAVAILABLE;
}

void cscode_wamr_evict(const char *ext_id) { (void)ext_id; }
void cscode_wamr_evict_all(void) {}

#endif
