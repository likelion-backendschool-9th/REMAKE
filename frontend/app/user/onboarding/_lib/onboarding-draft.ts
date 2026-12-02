// 온보딩 1단계(가구원 수) 값을 2단계(알레르기) 완료까지 들고 있는 임시 보관(#96).
// 두 단계 값은 마지막에 API 4(PUT /user/onboarding)로 한 번에 저장한다(domain-rules 1).
// 새로고침해도 남도록 이 탭의 sessionStorage에 두고, 저장소를 못 쓰면 메모리에만 둔다. 저장에 성공하면 지운다.

const DRAFT_KEY = "remake.onboardingHousehold";
const MIN_HOUSEHOLD = 1;
const MAX_HOUSEHOLD = 50;

let memoryDraft: number | null = null;

function isHouseholdSize(value: unknown): value is number {
  return (
    typeof value === "number" &&
    Number.isInteger(value) &&
    value >= MIN_HOUSEHOLD &&
    value <= MAX_HOUSEHOLD
  );
}

export function saveHouseholdDraft(householdSize: number) {
  memoryDraft = householdSize;
  try {
    sessionStorage.setItem(DRAFT_KEY, String(householdSize));
  } catch {
    // 메모리 값만 쓴다
  }
}

/** 1단계에서 넣은 가구원 수. 없거나 범위를 벗어나면 null(1단계부터 다시) */
export function readHouseholdDraft(): number | null {
  let stored: number | null = null;
  try {
    const raw = sessionStorage.getItem(DRAFT_KEY);
    stored = raw === null ? null : Number(raw);
  } catch {
    // 메모리 값만 쓴다
  }
  const value = stored ?? memoryDraft;
  return isHouseholdSize(value) ? value : null;
}

export function clearOnboardingDraft() {
  memoryDraft = null;
  try {
    sessionStorage.removeItem(DRAFT_KEY);
  } catch {
    // 지울 것이 없다
  }
}
