# JSON Tools (`.csext` Example Extension)

Reference sandboxed extension for **Crimson Studio Code (`dev.cscode`)**, written in **Blood `0.0.25`** and compiled to `wasm32-unknown-unknown` with `BLOOD_CPU=-mno-simd128` (zero imports).

## Exported Hooks
- `ext_api_version() -> i32` — returns `1`
- `ext_format_json(in_ptr, in_len, out_ptr, out_len) -> i32` — 2-space pretty-printer
- `ext_minify_json(in_ptr, in_len, out_ptr, out_len) -> i32` — compact serializer
- `ext_lint_json(in_ptr, in_len, out_ptr, out_len) -> i32` — `OK` or `ERR\tline\tcol\tmessage`
