#include <assert.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "cscode_wamr.h"

static uint8_t *read_file(const char *path, size_t *out_len) {
    FILE *f = fopen(path, "rb");
    if (!f) {
        fprintf(stderr, "FAIL: cannot open %s\n", path);
        exit(1);
    }
    fseek(f, 0, SEEK_END);
    long sz = ftell(f);
    fseek(f, 0, SEEK_SET);
    if (sz <= 0) {
        fclose(f);
        fprintf(stderr, "FAIL: empty wasm %s\n", path);
        exit(1);
    }
    uint8_t *buf = (uint8_t *)malloc((size_t)sz);
    assert(buf != NULL);
    size_t got = fread(buf, 1, (size_t)sz, f);
    fclose(f);
    assert(got == (size_t)sz);
    *out_len = (size_t)sz;
    return buf;
}

int main(int argc, char **argv) {
    if (argc < 2) {
        fprintf(stderr, "usage: %s <path-to-main.wasm>\n", argv[0]);
        return 2;
    }
    assert(cscode_wamr_is_available() == 1);

    size_t wasm_len = 0;
    uint8_t *wasm = read_file(argv[1], &wasm_len);
    char err[256];
    uint8_t out[4096];
    size_t out_written = 0;
    int32_t plugin_rc = 0;

    /* 1. ext_api_version() == 1 */
    int32_t api_ver = 0;
    int rc = cscode_wamr_call_i32(
        "dev.cscode.json-tools", wasm, wasm_len, "ext_api_version",
        128u, 5000000, 2500u, &api_ver, err, sizeof(err)
    );
    if (rc != CSCODE_WAMR_OK || api_ver != 1) {
        fprintf(stderr, "FAIL: ext_api_version rc=%d api_ver=%d err=%s\n", rc, api_ver, err);
        return 1;
    }
    printf("PASS [1/6] ext_api_version -> %d\n", api_ver);

    /* 2. ext_format_json formats minified JSON cleanly */
    const char *minified = "{\"name\":\"CS Code\",\"items\":[1,2,3]}";
    memset(out, 0, sizeof(out));
    rc = cscode_wamr_call_doc_fn(
        "dev.cscode.json-tools", wasm, wasm_len, "ext_format_json",
        (const uint8_t *)minified, strlen(minified),
        128u, 5000000, 2500u, out, sizeof(out) - 1, &out_written, &plugin_rc, err, sizeof(err)
    );
    if (rc != CSCODE_WAMR_OK || plugin_rc <= 0 || strstr((char *)out, "\n  \"name\": \"CS Code\"") == NULL) {
        fprintf(stderr, "FAIL: ext_format_json rc=%d plugin_rc=%d out=%s err=%s\n", rc, plugin_rc, (char *)out, err);
        return 1;
    }
    printf("PASS [2/6] ext_format_json -> %zu bytes formatted\n", out_written);

    /* 3. ext_minify_json minifies formatted JSON cleanly */
    size_t fmt_len = out_written;
    char fmt_copy[4096];
    memcpy(fmt_copy, out, fmt_len);
    fmt_copy[fmt_len] = '\0';
    memset(out, 0, sizeof(out));
    rc = cscode_wamr_call_doc_fn(
        "dev.cscode.json-tools", wasm, wasm_len, "ext_minify_json",
        (const uint8_t *)fmt_copy, fmt_len,
        128u, 5000000, 2500u, out, sizeof(out) - 1, &out_written, &plugin_rc, err, sizeof(err)
    );
    if (rc != CSCODE_WAMR_OK || plugin_rc <= 0 || out_written >= fmt_len || strchr((char *)out, '\n') != NULL) {
        fprintf(stderr, "FAIL: ext_minify_json rc=%d plugin_rc=%d out=%s err=%s\n", rc, plugin_rc, (char *)out, err);
        return 1;
    }
    printf("PASS [3/6] ext_minify_json -> %zu bytes (was %zu)\n", out_written, fmt_len);

    /* 4. ext_lint_json accepts valid JSON and rejects invalid JSON with ERR\tline\tcol */
    memset(out, 0, sizeof(out));
    rc = cscode_wamr_call_doc_fn(
        "dev.cscode.json-tools", wasm, wasm_len, "ext_lint_json",
        (const uint8_t *)minified, strlen(minified),
        128u, 5000000, 2500u, out, sizeof(out) - 1, &out_written, &plugin_rc, err, sizeof(err)
    );
    if (rc != CSCODE_WAMR_OK || plugin_rc != 2 || strcmp((char *)out, "OK") != 0) {
        fprintf(stderr, "FAIL: ext_lint_json(valid) rc=%d plugin_rc=%d out=%s err=%s\n", rc, plugin_rc, (char *)out, err);
        return 1;
    }
    const char *bad_json = "{\n  \"x\": 1,\n}";
    memset(out, 0, sizeof(out));
    rc = cscode_wamr_call_doc_fn(
        "dev.cscode.json-tools", wasm, wasm_len, "ext_lint_json",
        (const uint8_t *)bad_json, strlen(bad_json),
        128u, 5000000, 2500u, out, sizeof(out) - 1, &out_written, &plugin_rc, err, sizeof(err)
    );
    if (rc != CSCODE_WAMR_OK || plugin_rc <= 0 || strncmp((char *)out, "ERR\t3\t1\t", 8) != 0) {
        fprintf(stderr, "FAIL: ext_lint_json(bad) rc=%d plugin_rc=%d out=%s err=%s\n", rc, plugin_rc, (char *)out, err);
        return 1;
    }
    printf("PASS [4/6] ext_lint_json -> valid='OK', invalid='%s'\n", (char *)out);

    /* 5. Instruction metering budget cleanly traps an over-budget call without crashing host */
    memset(err, 0, sizeof(err));
    rc = cscode_wamr_call_doc_fn(
        "dev.cscode.json-tools", wasm, wasm_len, "ext_format_json",
        (const uint8_t *)minified, strlen(minified),
        64u, 50, 2500u, out, sizeof(out) - 1, &out_written, &plugin_rc, err, sizeof(err)
    );
    if (rc != CSCODE_WAMR_ERR_TRAP && rc != CSCODE_WAMR_ERR_ALLOC) {
        fprintf(stderr, "FAIL: expected trap on 50-instruction budget, got rc=%d plugin_rc=%d err=%s\n", rc, plugin_rc, err);
        return 1;
    }
    printf("PASS [5/6] instruction limit trap -> rc=%d msg='%s'\n", rc, err);

    /* 6. Linear memory page cap (17 pages ~= 1.06 MiB) blocks over-cap 1.2 MiB allocation */
    size_t big_len = 1200000u;
    uint8_t *big_in = (uint8_t *)malloc(big_len);
    assert(big_in != NULL);
    memset(big_in, ' ', big_len);
    big_in[0] = '{';
    big_in[big_len - 1u] = '}';
    memset(err, 0, sizeof(err));
    rc = cscode_wamr_call_doc_fn(
        "dev.cscode.json-tools", wasm, wasm_len, "ext_format_json",
        big_in, big_len,
        17u, 5000000, 2500u, out, sizeof(out) - 1, &out_written, &plugin_rc, err, sizeof(err)
    );
    free(big_in);
    if (rc != CSCODE_WAMR_ERR_ALLOC && rc != CSCODE_WAMR_ERR_TRAP) {
        fprintf(stderr, "FAIL: expected OOM/trap under 17-page cap for 1.2 MiB input, got rc=%d plugin_rc=%d err=%s\n", rc, plugin_rc, err);
        return 1;
    }
    printf("PASS [6/6] max_memory_pages=17 cap -> rc=%d msg='%s'\n", rc, err);

    cscode_wamr_evict_all();
    free(wasm);
    printf("OK: all 6 WAMR-2.4.6 sandbox smoke checks passed\n");
    return 0;
}
