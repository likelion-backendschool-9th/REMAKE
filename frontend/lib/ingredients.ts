// 재료 공통 값: 카테고리 12개(ERD 부록 A 순서), 보관 위치 3개, 냉장고 단위 9개(domain-rules "Units").
// 냉장고·재료 추가·수정에서 쓰고, 이후 영수증·장바구니도 같은 값을 쓴다.

export const CATEGORIES = [
  { code: "VEGETABLE", name: "채소", image: "vegetable" },
  { code: "MEAT", name: "육류", image: "meat" },
  { code: "FRUIT", name: "과일", image: "fruit" },
  { code: "SEAFOOD", name: "해산물", image: "seafood" },
  { code: "DAIRY_EGG", name: "달걀·유제품", image: "dairy-egg" },
  { code: "GRAIN", name: "곡류·면·빵", image: "grain" },
  { code: "BEAN_TOFU", name: "두부·콩류", image: "bean-tofu" },
  { code: "PROCESSED", name: "가공·냉동식품", image: "processed" },
  { code: "SIDE_DISH", name: "김치·반찬", image: "side-dish" },
  { code: "SEASONING", name: "양념", image: "seasoning" },
  { code: "BEVERAGE", name: "음료", image: "beverage" },
  { code: "ETC", name: "기타", image: "etc" },
] as const;

export type CategoryCode = (typeof CATEGORIES)[number]["code"];

export function getCategory(code: CategoryCode) {
  return CATEGORIES.find((category) => category.code === code) ?? CATEGORIES[CATEGORIES.length - 1];
}

/** 카테고리 기본 이미지(재료 행 왼쪽 그림, 3:2) */
export function getCategoryImage(code: CategoryCode): string {
  return `/images/categories/${getCategory(code).image}.webp`;
}

/** 개별 이미지가 없으면 기존 카테고리 WebP를 표시한다. */
export function getIngredientImage(code: CategoryCode, imageUrl?: string): string {
  return imageUrl && !imageUrl.startsWith("/images/categories/")
    ? imageUrl
    : getCategoryImage(code);
}

/** 보관 위치. label=선택 시트·설정 값, place=재료 행 부제("냉동실 · 600g") */
export const STORAGES = [
  { code: "FRIDGE", label: "냉장", place: "냉장실" },
  { code: "FREEZER", label: "냉동", place: "냉동실" },
  { code: "PANTRY", label: "실온", place: "실온" },
] as const;

export type StorageCode = (typeof STORAGES)[number]["code"];

export function getStorage(code: StorageCode) {
  return STORAGES.find((storage) => storage.code === code) ?? STORAGES[0];
}

/** 냉장고 단위 9개. step=단위가 처음 정해질 때 채우는 수량(firstAmount, blueprint §10: g·ml 50, kg·L 0.5, 나머지 1) */
export const FRIDGE_UNITS = {
  G: { label: "g", step: 50 },
  KG: { label: "kg", step: 0.5 },
  ML: { label: "ml", step: 50 },
  L: { label: "L", step: 0.5 },
  EA: { label: "개", step: 1 },
  PACK: { label: "팩", step: 1 },
  BUNCH: { label: "단", step: 1 },
  PIECE: { label: "쪽", step: 1 },
  SHEET: { label: "장", step: 1 },
} as const;

export type FridgeUnit = keyof typeof FRIDGE_UNITS;

/** g·ml을 보일 때 바꿀 큰 단위(1000g = 1kg, 1000ml = 1L) */
const LARGER_UNITS: Partial<Record<RecipeUnit, "KG" | "L">> = { G: "KG", ML: "L" };

/**
 * 보일 수량과 단위. 1000 이상인 정수 g·ml은 kg·L로 바꾼다(1500g → 1.5kg).
 * 냉장고는 사용자 결정 12/7(#675), 레시피 재료·장바구니는 #689에서 같은 규칙으로 정했다.
 * 보이는 것만 바꾸고 저장 단위·수량은 서버가 내려준 그대로다. 소수가 있는 g·ml(1234.5g)은
 * kg으로 바꾸면 소수점 아래 3자리를 넘어 값이 잘리므로 그대로 둔다
 */
export function toShownAmount<U extends RecipeUnit>(
  amount: number,
  unit: U,
): { amount: number; unit: U | "KG" | "L" } {
  const larger = LARGER_UNITS[unit];
  if (!larger || amount < 1000 || !Number.isInteger(amount)) return { amount, unit };
  return { amount: amount / 1000, unit: larger };
}

/** 600, "G" → "600g" / 1500, "G" → "1.5kg" / 1, "BUNCH" → "1단" */
export function formatAmount(amount: number, unit: FridgeUnit): string {
  const shown = toShownAmount(amount, unit);
  return `${shown.amount}${FRIDGE_UNITS[shown.unit].label}`;
}

/**
 * 수량 입력칸 아래에 보일 환산(입력칸은 저장 단위로 받는다). "1500", "G" → "= 1.5kg".
 * 비었거나 숫자가 아니거나 바뀌지 않는 수량(999g, 1234.5g, 3개)이면 없음
 */
export function formatAmountConversion(typed: string, unit: FridgeUnit): string | undefined {
  const amount = Number(typed);
  if (!typed.trim() || !Number.isFinite(amount)) return undefined;
  return toShownAmount(amount, unit).unit === unit ? undefined : `= ${formatAmount(amount, unit)}`;
}

/** 레시피·장바구니 단위 14개 이름(domain-rules "Units"). 냉장고 단위 9개 + 계량 단위 5개 */
export const UNIT_LABELS = {
  ...Object.fromEntries(Object.entries(FRIDGE_UNITS).map(([code, { label }]) => [code, label])),
  TBSP: "큰술",
  TSP: "작은술",
  CUP: "컵",
  PINCH: "꼬집",
  TO_TASTE: "약간",
} as Record<FridgeUnit | "TBSP" | "TSP" | "CUP" | "PINCH" | "TO_TASTE", string>;

export type RecipeUnit = keyof typeof UNIT_LABELS;

/**
 * 레시피 재료·장바구니 수량. 2, "TBSP" → "2큰술" / 1500, "G" → "1.5kg"(냉장고와 같은 규칙, #689) /
 * 양이 없거나 TO_TASTE면 "약간"(domain-rules 표기)
 */
export function formatUnitAmount(amount: number | null, unit: RecipeUnit): string {
  if (amount === null || unit === "TO_TASTE") return UNIT_LABELS.TO_TASTE;
  const shown = toShownAmount(amount, unit);
  return `${shown.amount}${UNIT_LABELS[shown.unit]}`;
}
