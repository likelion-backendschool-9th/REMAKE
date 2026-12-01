/** 공유 사진은 기기 안에서 처리한다. 원본 파일을 API에 전달하지 않는다. */
export const SHARED_PHOTO_MAX_BYTES = 5 * 1024 * 1024;
// 전처리 시작값이며 서버 정책이 아니다. 작은 이미지는 확대하지 않는다.
const INITIAL_LONG_EDGE = 2000;
const INITIAL_QUALITY = 0.8;

export class PhotoProcessingError extends Error {
  constructor(message = "사진을 처리하지 못했어요. 다른 사진을 선택해 주세요") {
    super(message);
    this.name = "PhotoProcessingError";
  }
}

type PhotoFormat = "image/jpeg" | "image/png" | "image/webp" | "heic";

/** MIME이 비거나 잘못된 파일도 실제 헤더로 구분한다. GIF·SVG 등은 받지 않는다. */
async function photoFormat(file: Blob): Promise<PhotoFormat> {
  const bytes = new Uint8Array(await file.slice(0, 80).arrayBuffer());
  const ascii = (start: number, end: number) => String.fromCharCode(...bytes.slice(start, end));
  if (bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff) return "image/jpeg";
  if (bytes[0] === 0x89 && ascii(1, 8) === "PNG\r\n\x1a\n") return "image/png";
  if (ascii(0, 4) === "RIFF" && ascii(8, 12) === "WEBP") return "image/webp";
  if (ascii(4, 8) === "ftyp") {
    const brands = [ascii(8, 12)];
    const boxSize = bytes.length >= 4 ? new DataView(bytes.buffer).getUint32(0) : 0;
    for (let i = 16; i + 4 <= Math.min(bytes.length, boxSize); i += 4) brands.push(ascii(i, i + 4));
    if (
      !brands.includes("avif") &&
      !brands.includes("avis") &&
      brands.some((brand) =>
        ["heic", "heix", "hevc", "hevx", "heim", "heis", "hevm", "hevs", "mif1", "msf1"].includes(
          brand,
        ),
      )
    )
      return "heic";
  }
  throw new PhotoProcessingError("JPEG·PNG·WebP·HEIC 사진을 선택해 주세요");
}

async function decodePhoto(blob: Blob): Promise<HTMLImageElement> {
  const url = URL.createObjectURL(blob);
  try {
    const image = new Image();
    image.src = url;
    await image.decode();
    return image;
  } finally {
    URL.revokeObjectURL(url);
  }
}

/** Safari 등은 HEIC를 직접 읽을 수 있다. 디코더는 네이티브 실패 때만 로드한다. */
async function loadPhoto(file: File, format: PhotoFormat): Promise<HTMLImageElement> {
  try {
    return await decodePhoto(new Blob([file], { type: format === "heic" ? "image/heic" : format }));
  } catch {
    if (format !== "heic") throw new PhotoProcessingError();
    try {
      const { heicTo } = await import("heic-to/csp");
      // 중간 PNG는 alpha를 보존하고, 아래에서 최종 WebP 축소·압축을 수행한다.
      const png = await heicTo({ blob: file, type: "image/png" });
      return await decodePhoto(png);
    } catch {
      throw new PhotoProcessingError("HEIC 사진을 변환하지 못했어요. 다른 사진을 선택해 주세요");
    }
  }
}

function encode(canvas: HTMLCanvasElement, type: string, quality: number): Promise<Blob> {
  return new Promise((resolve, reject) => {
    canvas.toBlob(
      (blob) => (blob ? resolve(blob) : reject(new PhotoProcessingError())),
      type,
      quality,
    );
  });
}

/** 매번 원본에서 그려 재압축의 누적 화질 저하를 피한다. */
export async function processSharedPhoto(file: File): Promise<File> {
  const format = await photoFormat(file);
  const image = await loadPhoto(file, format);
  const canvas = document.createElement("canvas");
  const context = canvas.getContext("2d");
  if (!context || !image.naturalWidth || !image.naturalHeight) throw new PhotoProcessingError();
  const scale = Math.min(1, INITIAL_LONG_EDGE / Math.max(image.naturalWidth, image.naturalHeight));
  let width = Math.max(1, Math.round(image.naturalWidth * scale));
  let height = Math.max(1, Math.round(image.naturalHeight * scale));
  try {
    for (let attempt = 0; attempt < 6; attempt++) {
      canvas.width = width;
      canvas.height = height;
      context.drawImage(image, 0, 0, width, height);
      // WebP는 alpha를 보존한다. 미지원 브라우저의 toBlob PNG 대체도 허용한다.
      const blob = await encode(
        canvas,
        "image/webp",
        Math.max(0.45, INITIAL_QUALITY - attempt * 0.1),
      );
      if (
        blob.size > 0 &&
        blob.size <= SHARED_PHOTO_MAX_BYTES &&
        ["image/jpeg", "image/png", "image/webp"].includes(blob.type)
      ) {
        if ((await photoFormat(blob)) !== blob.type) throw new PhotoProcessingError();
        const extension =
          blob.type === "image/webp" ? "webp" : blob.type === "image/png" ? "png" : "jpg";
        return new File([blob], `shared-photo.${extension}`, { type: blob.type });
      }
      width = Math.max(1, Math.floor(width * 0.75));
      height = Math.max(1, Math.floor(height * 0.75));
    }
    throw new PhotoProcessingError("처리한 사진도 5MiB를 초과해요. 다른 사진을 선택해 주세요");
  } finally {
    canvas.width = 0;
    canvas.height = 0;
    image.removeAttribute("src");
  }
}
