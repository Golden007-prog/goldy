// Host glue for Node or Supabase's Deno runtime. WASM has no network or filesystem imports.
export class Goldy {
  static async load(bytes) {
    const { instance } = await WebAssembly.instantiate(bytes, {});
    return new Goldy(instance.exports);
  }
  constructor(exports) { this.api = exports; }
  request(operation) {
    const data = new TextEncoder().encode(JSON.stringify(operation));
    if (data.length > 256 * 1024) throw new RangeError("Request too large.");
    const {memory, goldy_alloc, goldy_free, goldy_dispatch} = this.api;
    let dest = 0, cap = 32768;
    const src = goldy_alloc(data.length);
    if (!src) throw new Error("Allocation failed.");
    try {
      new Uint8Array(memory.buffer, src, data.length).set(data);
      for (let attempt = 0; attempt < 2; attempt++) {
        dest = goldy_alloc(cap);
        if (!dest) throw new Error("Allocation failed.");
        const n = goldy_dispatch(src, data.length, dest, cap);
        if (n > 0 && n <= cap) return JSON.parse(new TextDecoder().decode(new Uint8Array(memory.buffer, dest, n)));
        if (n <= 0 || n > 2097152) break;
        goldy_free(dest, cap);
        dest = 0;
        cap = n;
      }
      throw new Error("Invalid Goldy response.");
    } finally {
      data.fill(0);
      goldy_free(src, data.length);
      if (dest) goldy_free(dest, cap);
    }
  }
}
