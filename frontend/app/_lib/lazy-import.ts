// 지연 로딩(next/dynamic·import()) 실패를 배포 직후에도 복구한다(PR #694 리뷰).
// Blue/Green 배포로 이전 슬롯이 꺼지면, 앱을 켜 둔 채였던 화면이 나중에 받는 옛 조각(chunk) 주소가 404가 된다.
// 화면 이동은 Next가 새로고침으로 복구하지만 지연 로딩은 그대로 오류가 나서 app/error.tsx("다시 시도하기")가 뜨고,
// 다시 시도해도 같은 옛 주소를 부르므로 풀리지 않는다. 그래서 한 번 새로고침해 새 버전을 받게 한다.

/** 마지막으로 새로고침한 시각(sessionStorage). 새 버전에서도 실패하면 새로고침을 되풀이하지 않게 막는다 */
const RELOAD_AT_KEY = "remake:lazy-import-reload-at";
/** 이 시간 안에 다시 실패하면 새로고침하지 않고 오류를 그대로 던진다(오류 경계가 안내) */
const RELOAD_GUARD_MS = 10_000;

function claimReload(): boolean {
  // 오프라인이면 새로고침해도 받을 수 없다
  if (typeof window === "undefined" || !navigator.onLine) return false;
  try {
    const last = Number(window.sessionStorage.getItem(RELOAD_AT_KEY) ?? 0);
    if (Date.now() - last < RELOAD_GUARD_MS) return false;
    window.sessionStorage.setItem(RELOAD_AT_KEY, String(Date.now()));
    return true;
  } catch {
    // 저장소를 못 쓰면 반복을 막을 수 없으니 새로고침하지 않는다
    return false;
  }
}

/**
 * 불러오기 함수를 감싸, 실패하면 페이지를 한 번 새로고침한다. 새로고침하는 동안은 끝나지 않는 Promise를 돌려줘
 * 오류 화면이 잠깐 비치지 않게 한다. 10초 안에 다시 실패했거나 오프라인이면 원래 오류를 던진다.
 * 예: const Sheet = dynamic(reloadOnImportError(() => import("./Sheet").then((m) => m.Sheet)), { ssr: false });
 */
export function reloadOnImportError<T>(load: () => Promise<T>): () => Promise<T> {
  return () =>
    load().catch((error: unknown) => {
      if (!claimReload()) throw error;
      window.location.reload();
      return new Promise<T>(() => {});
    });
}
