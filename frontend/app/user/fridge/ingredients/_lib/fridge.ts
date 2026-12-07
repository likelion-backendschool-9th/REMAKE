// 냉장고 화면 값. 모양은 냉장고 목록 API(domain-rules 2) 응답에서 화면이 쓰는 것만 따랐다.
// 소비기한 상태(expiryStatus)와 문구(dDay)는 서버가 준 값을 그대로 보인다(기기 시계로 다시 계산하지 않음).
// 실제 화면은 서버 값(lib/queries/ingredients.ts)을 이 모양으로 바꿔 쓴다. SAMPLE_INGREDIENTS는 미리보기(app/dev)에서만 쓴다.

import type { ExpiryStatus } from "@/components/ExpiryLabel/ExpiryLabel";
import type { CategoryCode, FridgeUnit, StorageCode } from "@/lib/ingredients";

export type FridgeIngredient = {
  id: number;
  name: string;
  categoryCode: CategoryCode;
  imageUrl?: string;
  storage: StorageCode;
  amount: number;
  unit: FridgeUnit;
  expiryStatus: ExpiryStatus;
  /** 서버 문구 그대로. 예: "D-3", "D-DAY", "폐기-1" */
  dDay: string;
  /**
   * 같은 재료·같은 소비기한으로 묶인 원본 id(등록 순, 첫 번째가 id, #614). 2개 이상이면 수정할 때 원본을 고른다.
   * 사용·폐기는 id 하나로 보내면 서버가 묶음 전체에서 뺀다. 없으면 원본 하나다(미리보기 데이터)
   */
  ingredientIds?: number[];
};

/** 상태별 이름(목록 제목 "N개의 위험 재료", 요약 카드) */
export const STATUS_LABEL: Record<ExpiryStatus, string> = {
  DANGER: "위험",
  SOON: "임박",
  OK: "여유",
};

export const STATUS_ORDER: readonly ExpiryStatus[] = ["DANGER", "SOON", "OK"];

/** 마크업 확인용 값(피그마 p2-냉장고와 같음). 미리보기(app/dev)에서만 쓴다. 서버는 소비기한이 가까운 순으로 준다 */
export const SAMPLE_INGREDIENTS: FridgeIngredient[] = [
  {
    id: 1,
    name: "목살",
    categoryCode: "MEAT",
    storage: "FREEZER",
    amount: 600,
    unit: "G",
    expiryStatus: "DANGER",
    dDay: "폐기-1",
  },
  {
    id: 2,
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
    id: 3,
    name: "쪽파",
    categoryCode: "VEGETABLE",
    storage: "FRIDGE",
    amount: 1,
    unit: "BUNCH",
    expiryStatus: "SOON",
    dDay: "D-3",
  },
  {
    id: 4,
    name: "굴소스",
    categoryCode: "SEASONING",
    imageUrl: "/images/ingredients/oyster_sauce.webp",
    storage: "FRIDGE",
    amount: 350,
    unit: "ML",
    expiryStatus: "OK",
    dDay: "D-365",
  },
];

/** 알림 띠(서버 요약). messages가 있으면 세로 페이드로 순환 */
export type FridgeNotice = {
  message: string;
  messages?: readonly string[];
  unreadCount: number;
};

/** 알림 띠 예시. 미리보기(app/dev)에서만 쓴다 */
export const SAMPLE_NOTICE: FridgeNotice = {
  message: "당근의 소비기한이 임박했어요!",
  messages: [
    "당근의 소비기한이 임박했어요!",
    "우유의 소비기한이 지났어요!",
    "식단표 생성이 완료됐어요!",
    "식단표 생성에 실패했어요.",
  ],
  unreadCount: 4,
};
