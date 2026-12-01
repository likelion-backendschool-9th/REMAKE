// 고른 사진을 화면에 보여 줄 blob 주소. 같은 파일에는 같은 주소를 돌려줘서, 화면이 다시 그려지거나
// 개발 모드에서 한 번 더 마운트돼도 주소가 바뀌거나 끊기지 않는다.
// 주소 해제는 사진의 주인인 ReceiptCaptureProvider가 사진이 바뀌거나 지워질 때 revokeObjectUrl로 한다.
const urls = new WeakMap<File, string>();

export function getObjectUrl(file: File): string {
  let url = urls.get(file);
  if (!url) {
    url = URL.createObjectURL(file);
    urls.set(file, url);
  }
  return url;
}

export function revokeObjectUrl(file: File): void {
  const url = urls.get(file);
  if (!url) return;
  URL.revokeObjectURL(url);
  urls.delete(file);
}
