const MAX_LONG_EDGE = 2200;
const JPEG_QUALITY = 0.82;
const CONVERTIBLE_TYPES = new Set(["image/jpeg", "image/png", "image/webp"]);

/** Convert once on the device so scanning and final registration use the same file. */
export async function prepareReceiptImage(file: File): Promise<File> {
  const isHeic =
    file.type === "image/heic" || file.type === "image/heif" || /\.(heic|heif)$/i.test(file.name);
  if (!isHeic && !CONVERTIBLE_TYPES.has(file.type)) return file;

  let url = URL.createObjectURL(file);
  const canvas = document.createElement("canvas");
  try {
    const image = new Image();
    image.src = url;
    try {
      await image.decode();
    } catch (error) {
      if (!isHeic) throw error;
      const { heicTo } = await import("heic-to/csp");
      const png = await heicTo({ blob: file, type: "image/png" });
      URL.revokeObjectURL(url);
      url = URL.createObjectURL(png);
      image.src = url;
      await image.decode();
    }

    const longEdge = Math.max(image.naturalWidth, image.naturalHeight);
    if (longEdge === 0 || (file.type === "image/jpeg" && longEdge <= MAX_LONG_EDGE)) return file;
    const scale = Math.min(1, MAX_LONG_EDGE / longEdge);
    canvas.width = Math.max(1, Math.round(image.naturalWidth * scale));
    canvas.height = Math.max(1, Math.round(image.naturalHeight * scale));
    const context = canvas.getContext("2d", { alpha: false });
    if (!context) return file;

    // Transparent PNGs should retain a light background for OCR after JPEG encoding.
    context.fillStyle = "#fff";
    context.fillRect(0, 0, canvas.width, canvas.height);
    context.imageSmoothingQuality = "high";
    context.drawImage(image, 0, 0, canvas.width, canvas.height);
    const jpeg = await new Promise<Blob | null>((resolve) =>
      canvas.toBlob(resolve, "image/jpeg", JPEG_QUALITY),
    );
    if (!jpeg || jpeg.type !== "image/jpeg" || jpeg.size === 0) return file;
    // Use JPEG for HEIC and WebP so the stored receipt is viewable and accepted by the API.
    if (jpeg.size >= file.size && !isHeic && file.type !== "image/webp") return file;

    return new File([jpeg], file.name.replace(/\.[^.]+$/, "") + ".jpg", {
      type: jpeg.type,
      lastModified: file.lastModified,
    });
  } catch {
    // Keep the original available for scanning if local image processing fails.
    return file;
  } finally {
    URL.revokeObjectURL(url);
    canvas.width = 0;
    canvas.height = 0;
  }
}
