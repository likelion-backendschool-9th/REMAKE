// 고른 사진을 화면에 보여 줄 blob 주소. 같은 파일에는 같은 주소를 돌려줘서, 화면이 다시 그려지거나
// 개발 모드에서 한 번 더 마운트돼도 주소가 바뀌거나 끊기지 않는다.
// 주소는 따로 해제하지 않는다(사진은 테스트 중 몇 장뿐이고, 탭을 닫으면 브라우저가 정리한다).
const urls = new WeakMap<File, string>();

export function getObjectUrl(file: File): string {
  let url = urls.get(file);
  if (!url) {
    url = URL.createObjectURL(file);
    urls.set(file, url);
  }
  return url;
}
