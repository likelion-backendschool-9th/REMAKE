// 레시피 생성(빠른·커스텀·다시 받기)이 끝나고 결과 화면(p4.1.3)으로 넘어갈 때 쓰는 것: 결과 주소와 남은 횟수 알림.
// 빠른 사용 버튼(/user 레이아웃)도 빠른 생성을 하므로 레시피 폴더가 아니라 /user에 둔다.

/** 생성·다시 받기 결과 주소(p4.1.3) */
export function recipeResultPath(recipeId: number): string {
  return `/user/recipe/results/${recipeId}`;
}

/** 레시피 홈에서 들어온 경우에만 생성 완료 후 기존 홈 기록을 재사용한다. */
export function customRecipeEntryPath(fromPath: string): string {
  return fromPath === "/user/recipe/saved-recipes"
    ? "/user/recipe/custom?from=recipe-home"
    : "/user/recipe/custom";
}

// 레시피 생성·다시 받기로 하루 횟수를 쓴 직후, 옮겨 간 결과 화면(p4.1.3)에서 남은 횟수를 한 번 알린다(#322).
// 남은 횟수는 화면에서 빼지 않고, 성공 뒤 다시 받은 API 27 값을 쓴다(blueprint §2 "프론트는 보여 주기만").
// 빠른 생성(p4.1)·커스텀 생성(p4.1.2)·다시 받기가 성공하면 mark → 결과 화면이 새 값을 받은 뒤 take.

type QuotaNotice = { recipeId: number; at: number };

let pending: QuotaNotice | null = null;

/** 방금 만든 레시피의 결과 화면에서 남은 횟수를 알리도록 남긴다. router.push 전에 부른다 */
export function markRecipeQuotaNotice(recipeId: number) {
  pending = { recipeId, at: Date.now() };
}

/** 이 레시피에 남긴 알림이 있으면 돌려준다(지우지 않음). at 이후에 받은 횟수 값만 쓴다 */
export function peekRecipeQuotaNotice(recipeId: number | null): QuotaNotice | null {
  return pending && pending.recipeId === recipeId ? pending : null;
}

/** 알린 뒤 지운다 */
export function clearRecipeQuotaNotice(recipeId: number) {
  if (pending?.recipeId === recipeId) pending = null;
}

/** 남은 횟수 토스트 문구. 0회는 토스트 대신 횟수 소진 스낵바를 띄운다 */
export function recipeQuotaLeftMessage(remaining: number) {
  return `레시피 생성 ${remaining}회 남았어요`;
}

/** 피그마 p4.1-레시피-생성 횟수 소진(6316:5339) 스낵바 문구. 홈 카드와 결과 화면이 같이 쓴다 */
export const RECIPE_QUOTA_EXHAUSTED_SNACKBAR = "레시피 생성 횟수를 모두 소진했어요";
