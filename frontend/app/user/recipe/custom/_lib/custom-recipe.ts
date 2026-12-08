// 커스텀 레시피(p4.1.2) 값. 고르기만 하고 직접 쓰는 칸은 없다(AGENTS.md: AI에 자유 입력 금지).
// 선택지 코드는 API 28 요청 값(api-summary "Custom option codes"), 이름은 피그마 p4.1.2 시트 문구.

import type { ExpiryStatus } from "@/components/ExpiryLabel/ExpiryLabel";
import type { AllergenCode } from "@/lib/allergens";
import type { CategoryCode, FridgeUnit, StorageCode } from "@/lib/ingredients";

type Option<T extends string> = { value: T; label: string };

export const TASTES = [
  { value: "MILD", label: "담백한 맛" },
  { value: "SPICY", label: "매콤한 맛" },
  { value: "SWEET", label: "달콤한 맛" },
  { value: "SALTY", label: "짭짤한 맛" },
  { value: "SOUR", label: "새콤한 맛" },
  { value: "NUTTY", label: "고소한 맛" },
] as const satisfies readonly Option<string>[];

export const COOK_TIMES = [
  { value: "ANY", label: "상관없음" },
  { value: "WITHIN_15", label: "15분 이내" },
  { value: "WITHIN_30", label: "30분 이내" },
  { value: "WITHIN_60", label: "1시간 이내" },
] as const satisfies readonly Option<string>[];

export const TOOLS = [
  { value: "FRYING_PAN", label: "프라이팬" },
  { value: "POT", label: "냄비" },
  { value: "MICROWAVE", label: "전자레인지" },
  { value: "AIR_FRYER", label: "에어프라이어" },
  { value: "OVEN", label: "오븐" },
  { value: "RICE_COOKER", label: "밥솥" },
] as const satisfies readonly Option<string>[];

export const METHODS = [
  { value: "STIR_FRY", label: "볶음" },
  { value: "GRILL", label: "구이" },
  { value: "STEAM", label: "찜" },
  { value: "BRAISE", label: "조림" },
  { value: "SOUP_STEW", label: "국 및 찌개" },
  { value: "SEASONED", label: "무침" },
  { value: "DEEP_FRY", label: "튀김" },
] as const satisfies readonly Option<string>[];

export const CUISINES = [
  { value: "KOREAN", label: "한식" },
  { value: "WESTERN", label: "양식" },
  { value: "CHINESE", label: "중식" },
  { value: "JAPANESE", label: "일식" },
  { value: "BUNSIK", label: "분식" },
  { value: "SIMPLE", label: "간편식" },
] as const satisfies readonly Option<string>[];

export type Taste = (typeof TASTES)[number]["value"];
export type CookTime = (typeof COOK_TIMES)[number]["value"];
export type Tool = (typeof TOOLS)[number]["value"];
export type Method = (typeof METHODS)[number]["value"];
export type Cuisine = (typeof CUISINES)[number]["value"];

/** 시트 하나에 하나만 고른다. 안 고르면 null(서버로 보내지 않음) */
export type CustomOptions = {
  taste: Taste | null;
  cookTime: CookTime | null;
  tool: Tool | null;
  method: Method | null;
  cuisine: Cuisine | null;
};

/** 커스텀 생성 요청(API 28 { mode: "CUSTOM", ... }). 고른 값의 ID·코드만 보낸다 */
export type CustomRecipeRequest = CustomOptions & {
  servings: number;
  ingredientIds: number[];
  allergenCodes: AllergenCode[];
};

/** 재료 선택 드로워 한 줄. 모양은 냉장고 목록(API 12) 응답을 따랐다 */
export type PickableIngredient = {
  id: number;
  name: string;
  categoryCode: CategoryCode;
  /** 냉장고 재료 그림(API 12, 냉장고 목록과 같은 값). 없으면 카테고리 그림을 쓴다 */
  imageUrl?: string;
  storage: StorageCode;
  amount: number;
  unit: FridgeUnit;
  expiryStatus: ExpiryStatus;
  /** 서버 문구 그대로. 예: "D-3", "D-DAY" */
  dDay: string;
  /** 소비기한이 지난 재료(API 12 dDay < 0). true면 고를 수 없다. 없으면 만료 아님(미리보기 호환) */
  isExpired?: boolean;
  /**
   * 냉장고 목록에서 같은 재료·같은 소비기한으로 묶인 원본 id(API 12, 첫 번째가 id, #614). 담아 둔 id가 대표가 아닐 때 그 줄을 찾는 데 쓴다.
   * 생성 요청에는 대표 id(id)만 보내고, 서버가 묶음의 원본 전부(예: 15ml + 5ml)로 펼친다. 없으면 원본 하나다(미리보기)
   */
  ingredientIds?: number[];
};

/**
 * BEVERAGE 카테고리 중 실제 요리에 쓰이는 사전 음료(식단표 #288 F1·서버 GenerationIngredients와 동일, 물 제외 2글자 이상).
 * 사전에 없는 BEVERAGE(예: 포카리스웨트·단백질 쉐이크)는 서버와 같이 제외한다.
 */
const COOKING_BEVERAGES = [
  "생수",
  "탄산수",
  "사이다",
  "주스",
  "오렌지주스",
  "사과주스",
  "커피",
  "녹차",
  "맥주",
  "소주",
  "막걸리",
  "와인",
  "코코아",
] as const;

/**
 * 카테고리와 무관하게 일반 가정 요리 재료로 부적합한 비조리 음료·간식 키워드(식단표 #288 F1 18종 + 실사용 비조리 키워드).
 * 공백 제거·소문자 기준으로 검사하며, "콜라"는 채소 "콜라비" 오탐을 막기 위해 정확 일치 + 브랜드명으로 별도 처리한다.
 */
const NON_COOKING_KEYWORDS = [
  "코카콜라",
  "제로콜라",
  "펩시",
  "탄산음료",
  "단백질쉐이크",
  "프로틴",
  "캔커피",
  "아메리카노",
  "믹스커피",
  "홍차",
  "보리차",
  "옥수수차",
  "이온음료",
  "에너지드링크",
  "요구르트음료",
  "두유음료",
  "식혜",
  "초콜릿",
  "아이스크림",
  "젤리",
  "사탕",
  "과자",
  "감자칩",
  "케이크",
  "쿠키",
  "잼",
] as const;

function normalizeName(name: string): string {
  return name.replace(/\s+/g, "").toLowerCase();
}

function isNonCookingItem(name: string): boolean {
  const normalized = normalizeName(name);
  if (normalized === "콜라") return true;
  return NON_COOKING_KEYWORDS.some((keyword) => normalized.includes(keyword));
}

function isCookingBeverage(name: string): boolean {
  const normalized = normalizeName(name);
  if (normalized === "물") return true;
  return COOKING_BEVERAGES.some((beverage) => normalized.includes(beverage));
}

/**
 * 레시피 재료로 고를 수 있는지. 소비기한이 지난 재료, 비조리 음료·간식, 사전에 없는 음료(BEVERAGE)는 고를 수 없다.
 * 요리용 사전 음료(와인·맥주·소주·막걸리·탄산수·사이다·주스·커피 등)는 서버 GenerationIngredients(#597)와 동일하게 허용한다.
 * 재료 선택 드로워와 커스텀 화면(냉장고에서 담아 둔 재료로 시작할 때·표시·생성 요청)이 같은 기준을 쓴다.
 */
export function isPickableIngredient(item: PickableIngredient): boolean {
  if (item.isExpired === true) return false;
  if (isNonCookingItem(item.name)) return false;
  if (item.categoryCode === "BEVERAGE") return isCookingBeverage(item.name);
  return true;
}

/** 화면 처음 값: 가구원 수(API 5, 식사 인원 기본값·제안), 내 냉장고 재료(API 12), 내 설정 알레르기(API 7) */
export type CustomRecipeDefaults = {
  householdSize: number;
  ingredients: PickableIngredient[];
  /** 프로필(API 5)의 재료 보충 설정. 없으면 켜짐으로 본다(미리보기 호환) */
  recipeSupplementEnabled?: boolean;
  /** 설정에 등록한 내 알레르기(API 7). 커스텀에서 기본 선택되며 해제할 수 없다 */
  myAllergens?: AllergenCode[];
};

/** 식사 인원 범위: 가구원 수와 같은 1~50 */
export const SERVINGS_MIN = 1;
export const SERVINGS_MAX = 50;

/** 미리보기용(피그마 p4.1.2-커스텀 레시피 생성-드로워 문구). 카테고리는 피그마 그림에 맞췄다 */
export const SAMPLE_CUSTOM_DEFAULTS: CustomRecipeDefaults = {
  householdSize: 1,
  ingredients: [
    {
      id: 1,
      name: "우유",
      categoryCode: "DAIRY_EGG",
      imageUrl: "/images/ingredients/milk.webp",
      storage: "FRIDGE",
      amount: 500,
      unit: "ML",
      expiryStatus: "DANGER",
      dDay: "D-DAY",
    },
    {
      id: 2,
      name: "쪽파",
      categoryCode: "VEGETABLE",
      storage: "FRIDGE",
      amount: 1,
      unit: "BUNCH",
      expiryStatus: "SOON",
      dDay: "D-3",
    },
    {
      id: 3,
      name: "굴소스",
      categoryCode: "SEASONING",
      imageUrl: "/images/ingredients/oyster_sauce.webp",
      storage: "FRIDGE",
      amount: 350,
      unit: "ML",
      expiryStatus: "OK",
      dDay: "D-20",
    },
    {
      id: 4,
      name: "야채 믹스",
      categoryCode: "VEGETABLE",
      storage: "FRIDGE",
      amount: 600,
      unit: "G",
      expiryStatus: "OK",
      dDay: "D-35",
    },
    {
      id: 5,
      name: "당근",
      categoryCode: "VEGETABLE",
      imageUrl: "/images/ingredients/carrot.webp",
      storage: "FRIDGE",
      amount: 1,
      unit: "KG",
      expiryStatus: "OK",
      dDay: "D-49",
    },
    {
      id: 6,
      name: "마스카르포네 치즈",
      categoryCode: "DAIRY_EGG",
      storage: "FRIDGE",
      amount: 200,
      unit: "G",
      expiryStatus: "OK",
      dDay: "D-120",
    },
    {
      id: 7,
      name: "초고추장",
      categoryCode: "SEASONING",
      imageUrl: "/images/ingredients/vinegared_chili_paste.webp",
      storage: "FRIDGE",
      amount: 500,
      unit: "ML",
      expiryStatus: "OK",
      dDay: "D-185",
    },
    {
      id: 8,
      name: "국간장",
      categoryCode: "SEASONING",
      storage: "FRIDGE",
      amount: 1,
      unit: "L",
      expiryStatus: "OK",
      dDay: "D-205",
    },
  ],
};
