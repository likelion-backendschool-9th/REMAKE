const MAX_LONG_EDGE = 2200;
const JPEG_QUALITY = 0.82;
const HEIC_DECODE_QUALITY = 0.92;
const CONVERTIBLE_TYPES = new Set(["image/jpeg", "image/png", "image/webp"]);

/** 기기에서 변환한 파일을 OCR과 최종 등록에 함께 사용한다. */
export async function prepareReceiptImage(file: File): Promise<File> {
  const isHeic =
    file.type === "image/heic" || file.type === "image/heif" || /\.(heic|heif)$/i.test(file.name);
  if (!isHeic && !CONVERTIBLE_TYPES.has(file.type)) return file;

  let url = URL.createObjectURL(file);
  const canvas = document.createElement("canvas");
  try {
    let decodedJpeg: Blob | undefined;
    const image = new Image();
    image.src = url;
    try {
      await image.decode();
    } catch (error) {
      if (!isHeic) throw error;
      const { heicTo } = await import("heic-to/csp");
      // 원본 크기의 중간 PNG를 만들지 않는다. 축소가 필요할 때의 재인코딩을 고려해 품질을 높게 둔다.
      decodedJpeg = await heicTo({ blob: file, type: "image/jpeg", quality: HEIC_DECODE_QUALITY });
      URL.revokeObjectURL(url);
      url = URL.createObjectURL(decodedJpeg);
      image.src = url;
      await image.decode();
    }

    const longEdge = Math.max(image.naturalWidth, image.naturalHeight);
    if (longEdge === 0 || (file.type === "image/jpeg" && longEdge <= MAX_LONG_EDGE)) return file;
    if (decodedJpeg && longEdge <= MAX_LONG_EDGE) return toJpegFile(decodedJpeg, file);
    const scale = Math.min(1, MAX_LONG_EDGE / longEdge);
    canvas.width = Math.max(1, Math.round(image.naturalWidth * scale));
    canvas.height = Math.max(1, Math.round(image.naturalHeight * scale));
    const context = canvas.getContext("2d", { alpha: false });
    if (!context) return file;

    // 투명한 PNG는 OCR에서 글자가 잘 보이도록 흰 배경에 합성한다.
    context.fillStyle = "#fff";
    context.fillRect(0, 0, canvas.width, canvas.height);
    context.imageSmoothingQuality = "high";
    context.drawImage(image, 0, 0, canvas.width, canvas.height);
    const jpeg = await new Promise<Blob | null>((resolve) =>
      canvas.toBlob(resolve, "image/jpeg", JPEG_QUALITY),
    );
    if (!jpeg || jpeg.type !== "image/jpeg" || jpeg.size === 0) return file;
    // HEIC와 WebP는 API가 받을 수 있고 화면에서 표시할 수 있는 JPEG로 바꾼다.
    if (jpeg.size >= file.size && !isHeic && file.type !== "image/webp") return file;

    return toJpegFile(jpeg, file);
  } catch {
    // 기기에서 변환하지 못하면 원본으로 스캔을 시도한다.
    return file;
  } finally {
    URL.revokeObjectURL(url);
    canvas.width = 0;
    canvas.height = 0;
  }
}

function toJpegFile(jpeg: Blob, source: File): File {
  return new File([jpeg], source.name.replace(/\.[^.]+$/, "") + ".jpg", {
    type: "image/jpeg",
    lastModified: source.lastModified,
  });
}
