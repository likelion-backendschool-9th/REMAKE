// 재료 수정 입력(IngredientDraft)을 API 16 요청과 E23 edit_field로 바꾼다. 바뀐 값만 보낸다.
// 단위는 받지 않는다(서버가 이름·카테고리로 다시 정함). 가격은 비우면 null(삭제), 바뀌지 않았으면 키를 뺀다.

import type { ClientEventProperties } from "@/lib/events";
import type { IngredientDetail, IngredientDraft } from "@/lib/ingredient-form";
import type { IngredientDetailData, UpdateIngredientBody } from "@/lib/queries/ingredients";

/**
 * 사용·폐기 기록이 있는 재료의 남은 양을 지금보다 크게 고쳐 거절됐을 때 보이는 문구(#609).
 * 서버는 INVALID_INPUT + fieldErrors.amount로 거절한다(다른 입력 오류와 칸으로 구분, #394)
 */
export const REMAINING_ONLY_MESSAGE =
  "사용하거나 버린 기록이 있는 재료는 남은 양을 줄이는 것만 할 수 있어요. 새로 산 재료는 새로 추가해 주세요";

type EditField = ClientEventProperties["ingredient_edited"]["edit_field"];

/** 바뀐 값만 담은 수정 본문. 화면 단위 확인(confirmedUnit)은 보낼 때 붙인다(withConfirmedUnit) */
export type EditedBody = Omit<UpdateIngredientBody, "confirmedUnit">;

/** 서버 상세(API 13)를 수정 화면이 쓰는 모양으로 */
export function toIngredientDetail(data: IngredientDetailData): IngredientDetail {
  return {
    id: data.id,
    name: data.name,
    categoryCode: data.categoryCode,
    imageUrl: data.imageUrl,
    storage: data.storage,
    expirationDate: data.expirationDate,
    price: data.price ?? null,
    amount: data.amount,
    unit: data.unit,
  };
}

/** 저장된 값과 입력을 견주어 바뀐 필드만 요청 본문에 담는다 */
export function toUpdateBody(draft: IngredientDraft, saved: IngredientDetail): EditedBody {
  const body: EditedBody = {};
  const name = draft.name.trim();
  if (name !== saved.name) body.name = name;
  if (draft.categoryCode && draft.categoryCode !== saved.categoryCode) {
    body.categoryCode = draft.categoryCode;
  }
  if (draft.storage && draft.storage !== saved.storage) body.storage = draft.storage;
  if (draft.expirationDate && draft.expirationDate !== saved.expirationDate) {
    body.expirationDate = draft.expirationDate;
  }
  if (draft.amount !== saved.amount) body.amount = draft.amount;
  if (draft.price !== saved.price) body.price = draft.price;
  return body;
}

/** 이름·카테고리를 바꾸는지. 서버가 단위를 다시 정할 수 있는 수정이다 */
export function changesUnitSource(body: EditedBody): boolean {
  return body.name !== undefined || body.categoryCode !== undefined;
}

/**
 * 이름·카테고리나 수량을 바꿀 때 화면이 보여 준 단위를 confirmedUnit으로 붙인다(#607).
 * 이름·카테고리: 서버가 단위를 다시 정하는 경우라, 화면을 연 뒤 사전 단위가 바뀌었으면 거절된다.
 * 수량: 그 사이 다른 기기에서 이름을 바꿔 단위가 달라졌으면, 본 적 없는 단위로 숫자가 저장되지 않게 거절된다(#607 리뷰).
 * 보관 위치·소비 기한·가격만 바꿀 때는 단위와 상관없어 붙이지 않는다
 */
export function withConfirmedUnit(
  body: EditedBody,
  unit: IngredientDraft["unit"],
): UpdateIngredientBody {
  const needsUnit = changesUnitSource(body) || body.amount !== undefined;
  return needsUnit && unit ? { ...body, confirmedUnit: unit } : body;
}

const EDIT_FIELD_BY_KEY: Record<keyof EditedBody, EditField> = {
  name: "name",
  categoryCode: "category",
  storage: "storage",
  expirationDate: "expiration",
  amount: "amount",
  price: "price",
};

/** 보낸 값에 해당하는 E23 edit_field 목록 */
export function editedFields(body: EditedBody): EditField[] {
  return (Object.keys(body) as (keyof EditedBody)[]).map((key) => EDIT_FIELD_BY_KEY[key]);
}
