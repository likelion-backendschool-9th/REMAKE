// 커스텀 레시피 재료 바구니: 냉장고 재료 시트의 "커스텀 재료에 담기"로 담아 둔 내 냉장고 재료 id(이 기기 localStorage).
// - 커스텀 레시피 화면(p4.1.2)을 열면 담은 재료(지금 냉장고에 있는 것만)를 미리 골라 둔다.
// - 그 화면에서 재료를 바꾸면 바구니도 같이 바꾸고, 레시피 생성에 성공하면 비운다.
// 화면 안내용 값이라 서버·이벤트로 보내지 않는다. 저장소를 못 쓰는 브라우저(사생활 보호 모드 등)에서는 빈 바구니로 본다.

const KEY = "remake.customRecipe.ingredientIds";
const EMPTY: readonly number[] = [];
const listeners = new Set<() => void>();

// useSyncExternalStore는 같은 값이면 같은 참조를 받아야 해서, 읽은 문자열이 같으면 이전 배열을 돌려준다
let cachedRaw: string | null = null;
let cachedIds: readonly number[] = EMPTY;

function parse(raw: string | null): readonly number[] {
  if (!raw) return EMPTY;
  try {
    const value: unknown = JSON.parse(raw);
    if (!Array.isArray(value)) return EMPTY;
    const ids = value.filter((id): id is number => Number.isInteger(id) && id > 0);
    return ids.length > 0 ? ids : EMPTY;
  } catch {
    return EMPTY;
  }
}

/** 담아 둔 재료 id. 담은 순서대로 */
export function readCustomBasket(): readonly number[] {
  let raw: string | null = null;
  try {
    raw = localStorage.getItem(KEY);
  } catch {
    return EMPTY;
  }
  if (raw !== cachedRaw) {
    cachedRaw = raw;
    cachedIds = parse(raw);
  }
  return cachedIds;
}

/** 서버 그림·첫 그림용 빈 바구니(useSyncExternalStore의 getServerSnapshot) */
export function emptyCustomBasket(): readonly number[] {
  return EMPTY;
}

function write(ids: readonly number[]) {
  try {
    if (ids.length === 0) localStorage.removeItem(KEY);
    else localStorage.setItem(KEY, JSON.stringify(ids));
  } catch {
    // 저장소를 못 쓰면 담기만 건너뛴다(커스텀 화면에서 직접 고를 수 있음)
  }
  listeners.forEach((listener) => listener());
}

/** 재료 하나를 담는다(이미 있으면 그대로). 담은 뒤 바구니를 돌려준다 */
export function addToCustomBasket(id: number): readonly number[] {
  const current = readCustomBasket();
  if (!current.includes(id)) write([...current, id]);
  return readCustomBasket();
}

/** 바구니를 이 목록으로 바꾼다(커스텀 화면에서 재료를 다시 골랐을 때) */
export function setCustomBasket(ids: readonly number[]) {
  write(ids);
}

/** 바구니를 비운다(레시피 생성에 성공했을 때) */
export function clearCustomBasket() {
  write(EMPTY);
}

/** 바구니가 바뀌면 알린다. 다른 탭에서 바꾼 것도 받는다 */
export function subscribeCustomBasket(listener: () => void): () => void {
  listeners.add(listener);
  const onStorage = (event: StorageEvent) => {
    if (event.key === KEY) listener();
  };
  window.addEventListener("storage", onStorage);
  return () => {
    listeners.delete(listener);
    window.removeEventListener("storage", onStorage);
  };
}
