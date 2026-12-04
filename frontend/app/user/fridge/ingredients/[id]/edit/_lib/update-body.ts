// 재료 수정 입력(IngredientDraft)을 API 16 요청과 E23 edit_field로 바꾼다. 바뀐 값만 보낸다.
// 단위는 받지 않는다(서버가 이름·카테고리로 다시 정함). 가격은 비우면 null(삭제), 바뀌지 않았으면 키를 뺀다.

import type { ClientEventProperties } from "@/lib/events";
import type { IngredientDetail, IngredientDraft } from "@/lib/ingredient-form";
import type { IngredientDetailData, UpdateIngredientBody } from "@/lib/queries/ingredients";

/** 수량이 사용·폐기 기록 때문에 거절됐을 때 보이는 문구(서버 오류 code는 INVALID_INPUT) */
export const AMOUNT_LOCKED_MESSAGE = "사용하거나 버린 기록이 있는 재료는 수량을 고칠 수 없어요";

type EditField = ClientEventProperties["ingredient_edited"]["edit_field"];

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
export function toUpdateBody(
  draft: IngredientDraft,
  saved: IngredientDetail,
): UpdateIngredientBody {
  const body: UpdateIngredientBody = {};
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

const EDIT_FIELD_BY_KEY: Record<keyof UpdateIngredientBody, EditField> = {
  name: "name",
  categoryCode: "category",
  storage: "storage",
  expirationDate: "expiration",
  amount: "amount",
  price: "price",
};

/** 보낸 값에 해당하는 E23 edit_field 목록 */
export function editedFields(body: UpdateIngredientBody): EditField[] {
  return (Object.keys(body) as (keyof UpdateIngredientBody)[]).map((key) => EDIT_FIELD_BY_KEY[key]);
}
