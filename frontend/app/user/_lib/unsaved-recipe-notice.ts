// 저장하지 않은 레시피의 생성 결과 화면(p4.1.3)을 떠날 때, 도착한 화면에 띄우는 스낵바 "미저장 레시피는 3일 후 사라져요 / 저장".
// 결과 화면(레시피 폴더)이 남기고 /user 레이아웃의 UnsavedRecipeSnackbar가 꺼내 띄우므로 /user에 둔다.
// 같은 레시피는 한 번만 알린다(저장 목록에서 다시 열었다 나갈 때마다 뜨지 않게). 새로고침해도 남도록 sessionStorage에도 둔다.
// 알린 것으로 치는 때는 스낵바를 실제로 띄울 때다. 저장 요청 중에 떠났다가 저장이 성공하면 알리지 않은 것으로 남는다.

/**
 * 스낵바 문구(12/8 이준호 결정). 저장하지 않은 레시피는 만든 뒤 3일 동안만 저장 목록에 남고, 그 뒤에는 목록에서만 빠진다(#681).
 * 지우지는 않으므로 "삭제"가 아니라 만료 전날 알림(#686 "내일 사라져요")과 같은 "사라져요"를 쓴다(PR #687 리뷰)
 */
export const UNSAVED_RECIPE_LEAVE_MESSAGE = "미저장 레시피는 3일 후 사라져요";

const NOTICED_STORAGE_KEY = "remake:unsaved-recipe-noticed";
/** 보관 개수 상한(오래된 것부터 버림) */
const MAX_NOTICED = 50;

/** 이미 알린 레시피 id(오래된 것부터). 처음 쓸 때 sessionStorage에서 읽는다 */
let noticed: number[] | null = null;
/** 띄우기를 기다리는 레시피 id. 한 번에 하나만(마지막으로 떠난 화면) */
let pending: number | null = null;
const listeners = new Set<() => void>();

function readNoticed(): number[] {
  if (noticed) return noticed;
  noticed = [];
  try {
    const parsed: unknown = JSON.parse(window.sessionStorage.getItem(NOTICED_STORAGE_KEY) ?? "[]");
    if (Array.isArray(parsed)) {
      noticed = parsed.filter((id): id is number => typeof id === "number");
    }
  } catch {
    // 저장소 접근 불가·깨진 값은 무시한다
  }
  return noticed;
}

function writeNoticed(ids: number[]) {
  noticed = ids;
  try {
    window.sessionStorage.setItem(NOTICED_STORAGE_KEY, JSON.stringify(ids));
  } catch {
    // 저장소를 못 쓰면 메모리 값만 쓴다
  }
}

/**
 * 저장하지 않았거나 저장·저장 취소 요청 중인 결과 화면을 떠났을 때 부른다. 이미 알린 레시피면 아무것도 하지 않는다.
 * 띄울지는 UnsavedRecipeSnackbar가 요청이 끝난 뒤의 저장 여부로 다시 판단한다
 */
export function requestUnsavedRecipeNotice(recipeId: number) {
  if (readNoticed().includes(recipeId)) return;
  pending = recipeId;
  for (const listener of listeners) listener();
}

/** 스낵바를 띄울 때 알린 레시피로 남긴다. 이미 알린 레시피면 false(띄우지 않는다) */
export function markUnsavedRecipeNoticed(recipeId: number): boolean {
  const ids = readNoticed();
  if (ids.includes(recipeId)) return false;
  writeNoticed([...ids, recipeId].slice(-MAX_NOTICED));
  return true;
}

/** 기다리는 알림을 꺼낸다(UnsavedRecipeSnackbar만 부른다) */
export function takeUnsavedRecipeNotice(): number | null {
  const recipeId = pending;
  pending = null;
  return recipeId;
}

export function subscribeUnsavedRecipeNotice(listener: () => void) {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}
