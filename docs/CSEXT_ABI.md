# Crimson Studio Extension (`.csext`) ABI v1

Verified directly against Blood `0.0.25` (`blood guide ffi`) and the compiled binary `examples/json-tools-ext/build/main.wasm` (`240,983 B`, `0` imports, `min_pages = 17`).

## Package Layout (`.csext` = ZIP / DEFLATE)
- `manifest.json` (required, UTF-8 JSON, <= 256 KiB):
  - `id`: lowercase `[a-z0-9._-]+`, <= 80 chars, no `..`
  - `name`: non-empty string, <= 80 chars
  - `version`: strict semver `X.Y.Z`
  - `apiVersion`: `1`
  - `description`, `author`, `license`: optional strings
  - `wasm`: relative `.wasm` path (e.g. `"main.wasm"`), validated for WebAssembly v1 magic `\0asm\x01\0\0\0`
  - `permissions`: allowlist only — `"document:read"`, `"document:format"`, `"document:lint"`, `"grammar:register"`, `"theme:register"`, `"command:register"`, `"lsp:external"`
  - `fileAssociations`: optional string array (e.g. `[".json", ".jsonc"]`)
  - `commands`: optional array of `{ "id": string, "title": string, "handler": string }`
- Archive safety rules enforced by Blood `cscode_validate_csext_file` / `cscode_validate_csext_bytes`:
  - Rejects `..`, `.`, leading `/`, Windows drive prefixes, backslashes, NUL/control bytes, duplicate case-insensitive paths, Unix symlinks (`S_IFLNK`), encrypted entries, unsupported compression methods, and zip-bomb limits (`256` entries, `16 MiB` single entry, `64 MiB` total uncompressed, `100:1` ratio above `64 KiB`).

## Blood `wasm32-unknown-unknown` Exports
Build extensions with:
```bash
BLOOD_CPU=-mno-simd128 blood build <pkg> --target wasm32-unknown-unknown --emit cdylib -o build/main.wasm
```

Verified exports in `examples/json-tools-ext/build/main.wasm`:
| Export | Signature | Role |
| :--- | :--- | :--- |
| `memory` | linear memory (`min = 17` pages ≈ `1.06 MiB`, capped by host) | Guest heap & I/O buffers |
| `__wasm_call_ctors` | `() -> ()` | Optional module constructors (called once after instantiation if present) |
| `blood_alloc` | `(size: i32, align: i32) -> i32` | Allocates aligned guest scratch memory (`align = 16`). Returns `0` on failure. |
| `blood_free` | `(ptr: i32, size: i32) -> ()` | Frees guest buffer allocated with `blood_alloc`. |
| `__blood_last_trap_ptr` | `() -> i32` | Blood trap info pointer (diagnostic; host inspects WAMR exception & destroys trapped instance). |
| `ext_api_version` | `() -> i32` | Must return `1` (`EXT_API_VERSION`). |
| `<handler>` | `(in_ptr: i32, in_len: i32, out_ptr: i32, out_len: i32) -> i32` | Document transform / lint function matching Blood `[u8], mut [u8] -> i32`. |

## Return Codes & Payload Contract
- `>= 0`: number of UTF-8 bytes written to `out_ptr` (must be `<= out_len`).
- `-1`: syntax error in document input.
- `-2`: invalid UTF-8 input.
- `-3`: output buffer too small (host retries once with a larger allocation, up to host cap).
- Lint handlers write either:
  - `OK`
  - `ERR\t<1-based-line>\t<1-based-col>\t<message>`

## Host Sandbox Contract (`WAMR-2.4.6`)
- Classic interpreter only (`WAMR_BUILD_INTERP=1`, `WAMR_BUILD_FAST_INTERP=0`, `WAMR_BUILD_AOT=0`, `WAMR_BUILD_JIT=0`).
- Zero ambient host access (`WAMR_BUILD_LIBC_BUILTIN=0`, `WAMR_BUILD_LIBC_WASI=0`, zero imported functions required).
- Hard caps enforced per call:
  - Linear memory ceiling via `wasm_runtime_instantiation_args_set_max_memory_pages` (`64` / `128` / `256` pages = `4` / `8` / `16 MiB`, configurable in Settings).
  - Instruction metering via `WAMR_BUILD_INSTRUCTION_METERING=1` + `wasm_runtime_set_instruction_count_limit`.
  - Wall-clock watchdog thread invoking `wasm_runtime_terminate` on timeout (`2500 ms` default).
- Bounded LRU cache of at most `2` instantiated modules; instances are destroyed immediately on trap, timeout, disable, reload, uninstall, or `onTrimMemory`.
- Input slice `(0, 0)` is used for empty inputs (Blood treats `(NULL, 0)` as an empty slice).
- Host validates all guest pointers with `wasm_runtime_validate_app_addr` before any `memcpy`.
