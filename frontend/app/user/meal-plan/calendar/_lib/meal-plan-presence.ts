// 이 기기에서 마지막으로 본 "식단표를 한 번이라도 만들었는지"(API 39 hasAnyMealPlan, localStorage).
// 달력(API 39)을 받는 동안 무엇을 보일지 정하는 데만 쓴다: 있음이면 달력 스켈레톤, 없음이면 빈 화면(p5-빈 리스트),
// 기록이 없으면(처음 들어옴·새 기기) 아무 모양도 정하지 않은 빈 자리. 식단표가 없는데 달력 스켈레톤이 잠깐 보였다가
// 빈 화면으로 바뀌던 깜빡임을 막는다. 응답이 오면 그 값으로 화면을 다시 정하고 기록도 고친다.
// 틀려도(다른 기기에서 처음 만듦, 같은 기기 다른 계정) 기다리는 동안의 모양만 어긋난다(app/_lib/auth/onboarded-login.ts와 같은 방식).
// true/false 하나만 남기고 개인정보는 담지 않는다.

const MEAL_PLAN_PRESENCE_KEY = "remake.hasMealPlan";

/** 마지막으로 본 값. 기록이 없거나 저장소를 못 쓰면(사생활 보호 모드 등) null */
export function readMealPlanPresence(): boolean | null {
  try {
    const value = localStorage.getItem(MEAL_PLAN_PRESENCE_KEY);
    if (value === "1") return true;
    if (value === "0") return false;
    return null;
  } catch {
    return null;
  }
}

/** 달력(API 39)을 받을 때마다 hasAnyMealPlan을 남긴다 */
export function writeMealPlanPresence(hasAnyMealPlan: boolean) {
  try {
    localStorage.setItem(MEAL_PLAN_PRESENCE_KEY, hasAnyMealPlan ? "1" : "0");
  } catch {
    // 남기지 못하면 다음에도 빈 자리로 기다린다
  }
}
