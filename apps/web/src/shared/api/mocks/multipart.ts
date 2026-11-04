/** A multipart part: a text field, or a file (name, type and size in bytes; the bytes themselves are not kept). */
export type MultipartPart = { kind: "field"; value: string } | { kind: "file"; filename: string; type: string; size: number };

const utf8 = new TextDecoder();

/** One char per byte (`TextDecoder("latin1")` is windows-1252 and remaps 0x80–0x9f). */
const bytesToChars = (bytes: Uint8Array) => {
  let out = "";
  for (let i = 0; i < bytes.length; i += 8192) out += String.fromCharCode(...bytes.subarray(i, i + 8192));
  return out;
};

/**
 * Reads a `multipart/form-data` request without `Request.formData()`: under jsdom the XHR body's `File`s are jsdom's,
 * which undici's form-data parser rejects. Good enough for the mocks (no nested multiparts, no transfer encodings).
 */
export async function readMultipart(request: Request): Promise<Map<string, MultipartPart>> {
  const boundary = /boundary=(?:"([^"]+)"|([^;]+))/u.exec(request.headers.get("Content-Type") ?? "");
  const parts = new Map<string, MultipartPart>();
  if (!boundary) return parts;
  const delimiter = `--${boundary[1] ?? boundary[2]}`;
  const bytes = new Uint8Array(await request.arrayBuffer());
  // One char per byte, so string offsets are byte offsets.
  const text = bytesToChars(bytes);
  for (const chunk of text.split(delimiter).slice(1)) {
    if (chunk.startsWith("--")) break;
    const headerEnd = chunk.indexOf("\r\n\r\n");
    if (headerEnd < 0) continue;
    const head = utf8.decode(Uint8Array.from(chunk.slice(0, headerEnd), (c) => c.charCodeAt(0)));
    const body = chunk.slice(headerEnd + 4, chunk.endsWith("\r\n") ? -2 : undefined);
    const name = /name="([^"]*)"/u.exec(head)?.[1];
    if (name === undefined) continue;
    const filename = /filename="([^"]*)"/u.exec(head)?.[1];
    if (filename !== undefined) {
      const type = /content-type:\s*([^\r\n]+)/iu.exec(head)?.[1]?.trim() ?? "application/octet-stream";
      parts.set(name, { kind: "file", filename, type, size: body.length });
    } else {
      parts.set(name, { kind: "field", value: utf8.decode(Uint8Array.from(body, (c) => c.charCodeAt(0))) });
    }
  }
  return parts;
}

/** A text field's value, `undefined` when absent or a file. */
export const fieldOf = (parts: Map<string, MultipartPart>, name: string): string | undefined => {
  const part = parts.get(name);
  return part?.kind === "field" ? part.value : undefined;
};
