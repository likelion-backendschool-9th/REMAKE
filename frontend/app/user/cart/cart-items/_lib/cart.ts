// 장바구니(p7) 값. 모양은 API 45(GET /user/cart-items) 응답 items 한 줄에서 화면이 쓰는 것만 따랐다.
// 서버 목록은 페이징이 없다. 그림은 서버 imageUrl을 쓰고, 없으면 카테고리 기본 이미지를 쓴다.

import { z } from "zod";

import { type CategoryCode, formatUnitAmount, type RecipeUnit } from "@/lib/ingredients";

export type CartItem = {
  id: number;
  /** 이 재료를 담게 한 레시피 이름(같은 재료라도 레시피가 다르면 따로 담긴다) */
  recipeTitle: string;
  name: string;
  categoryCode: CategoryCode;
  imageUrl?: string;
  /** 없으면 "약간"(TO_TASTE) */
  amount: number | null;
  unit: RecipeUnit;
  /** 밀도 환산으로 추정한 수량. 이전 응답·미리보기에서 없으면 false로 취급한다 */
  approximate?: boolean;
};

/**
 * 화면 한 줄. 서버는 레시피마다 따로 담지만(domain-rules 7) 장보기는 재료 기준이라,
 * 이름·단위가 같은 줄을 한 줄로 묶어 합계를 보이고 레시피별 줄은 펼쳐서 본다.
 */
export type CartGroup = {
  /** 이름·단위로 만든 키(React key·펼침 상태) */
  key: string;
  name: string;
  unit: RecipeUnit;
  categoryCode: CategoryCode;
  imageUrl?: string;
  /** 묶인 줄 수량의 합. 하나라도 없으면 없음("약간") */
  amount: number | null;
  /** 서버 순서(장바구니 id 오름차순) 그대로 */
  items: CartItem[];
  /** 구성 행 중 하나라도 근사값이면 true */
  approximate: boolean;
};

/** 이름·단위가 같은 줄을 묶는다. 묶음 순서는 각 재료가 처음 나온 순서다. */
export function groupCartItems(items: readonly CartItem[]): CartGroup[] {
  const groups = new Map<string, CartGroup>();
  for (const item of items) {
    const key = `${item.name}\u0000${item.unit}`;
    const group = groups.get(key);
    if (group) {
      group.items.push(item);
      group.approximate ||= Boolean(item.approximate);
      group.amount =
        group.amount === null || item.amount === null
          ? null
          : roundAmount(group.amount + item.amount);
    } else {
      groups.set(key, {
        key,
        name: item.name,
        unit: item.unit,
        categoryCode: item.categoryCode,
        imageUrl: item.imageUrl,
        amount: item.amount,
        items: [item],
        approximate: Boolean(item.approximate),
      });
    }
  }
  return [...groups.values()];
}

/** 저장된 수량 표시. 양이 없는 행은 기존 "약간" 표기를 유지한다. */
export function formatCartAmount(item: Pick<CartItem, "amount" | "unit" | "approximate">): string {
  const formatted = formatUnitAmount(item.amount, item.unit);
  return item.approximate && item.amount !== null ? `약 ${formatted}` : formatted;
}

/** 소수 3자리(numeric(10,3))로 맞춰 0.1 + 0.2 같은 오차를 없앤다 */
function roundAmount(value: number): number {
  return Math.round(value * 1000) / 1000;
}

/** 수량 최대값: 백엔드 numeric(10,3)과 같은 범위(정수 7자리, 1천만 미만) */
export const CART_AMOUNT_MAX = 9_999_999.999;

/** 수량 변경 입력: 숫자와 소수만(분수 없음, 소수 3자리까지, domain-rules "Units") */
export const cartAmountSchema = z.object({
  amount: z
    .string()
    .regex(/^\d+(\.\d{1,3})?$/, "숫자만 작성해 주세요(소수는 3자리까지)")
    .refine((value) => Number(value) > 0, "0보다 큰 수량을 작성해 주세요")
    .refine((value) => Number(value) <= CART_AMOUNT_MAX, "수량이 너무 커요"),
});

export type CartAmountForm = z.infer<typeof cartAmountSchema>;

/**
 * 마크업 확인용 값. 미리보기(app/dev)에서만 쓴다.
 * 피그마 p7-장바구니-레시피 리스트 펼치기(6293-4911)처럼 목살은 레시피 3개(200g씩, 총 600g)이고,
 * 마요네즈는 서버가 큰술을 ml로 바꿔 준 값(2큰술 → 30ml, #558)이다.
 */
export const SAMPLE_CART_ITEMS: CartItem[] = [
  { id: 1, recipeTitle: "목살 필라프", name: "목살", categoryCode: "MEAT", amount: 200, unit: "G" },
  { id: 2, recipeTitle: "제육 볶음", name: "목살", categoryCode: "MEAT", amount: 200, unit: "G" },
  {
    id: 3,
    recipeTitle: "목살 가지 볶음밥",
    name: "목살",
    categoryCode: "MEAT",
    amount: 200,
    unit: "G",
  },
  {
    id: 4,
    recipeTitle: "명란마요 오꼬노미야끼",
    name: "양상추",
    categoryCode: "VEGETABLE",
    imageUrl: "/images/ingredients/iceberg_lettuce.webp",
    amount: 1,
    unit: "EA",
  },
  {
    id: 5,
    recipeTitle: "명란마요 오꼬노미야끼",
    name: "마요네즈",
    categoryCode: "SEASONING",
    imageUrl: "/images/ingredients/mayonnaise.webp",
    amount: 30,
    unit: "ML",
  },
  {
    id: 6,
    recipeTitle: "유자 블루베리 스무디",
    name: "블루베리",
    categoryCode: "FRUIT",
    imageUrl: "/images/ingredients/blueberry.webp",
    amount: 200,
    unit: "G",
  },
];
