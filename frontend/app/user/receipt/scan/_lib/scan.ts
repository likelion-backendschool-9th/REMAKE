// 영수증 스캔 결과(p3.3) 값. 모양은 API 20(POST /user/receipts/scan) 응답을 따랐다.
// OCR 결과는 저장하지 않는다. 등록(API 21) 전까지 화면 상태로만 들고 있고, 품목 수정(p3.3.1)·추가(p3.3.2)도 이 상태를 고친다.

import type { ExpiryStatus } from "@/components/ExpiryLabel/ExpiryLabel";
import type { TextSheetCopyByKind } from "@/components/IngredientTextSheet/IngredientTextSheet";
import type { components } from "@/lib/api/schema";
import { dayjs, isDateOnly } from "@/lib/dayjs";
import type { IngredientDetail, IngredientDraft, UnitSource } from "@/lib/ingredient-form";
import type { CategoryCode, FridgeUnit, StorageCode } from "@/lib/ingredients";

import { RECEIPT_SCAN_PATH, RECEIPT_SCAN_RESULT_PATH } from "../../_lib/paths";

export type ScanItem = {
  /** API 20의 관측값은 수정 후에도 API 21에 전달한다. 생성 스키마 갱신 전 추가 계약(#173). */
  purchaseQuantity?: number | null;
  packageUnit?: FridgeUnit | null;
  unitsPerPackage?: number | null;
  volume?: components["schemas"]["Volume"] | null;
  requiresQuantityConfirmation?: boolean;
  confirmedUnit?: FridgeUnit;
  sourceName?: string | null;
  name: string;
  categoryCode: CategoryCode;
  /**
   * 품목 그림(API 20, 직접 추가·이름 변경은 API 14). 사전 재료 이미지이고 등록하면 냉장고에도 이 그림이 보인다.
   * 없거나 카테고리 그림 주소면 지금 카테고리 그림을 쓴다(getIngredientImage)
   */
  imageUrl?: string;
  storage: StorageCode;
  /** OCR이 양을 못 정하면 null("수량 측정 불가", 사용자가 수정 화면에서 넣는다. api-summary #173) */
  amount: number | null;
  /** 등록할 단위. 사전에 없는 품목(unitSource=DEFAULT)은 수량 시트에서 고른 단위일 수 있다(#642) */
  unit: FridgeUnit;
  /** 단위 출처(API 20, 직접 추가·이름 변경은 API 14). DEFAULT면 수정 화면 수량 시트에서 단위 칩을 고른다 */
  unitSource?: UnitSource;
  /** 원. 사용자가 지우면 null(재료 가격은 선택 항목) */
  price: number | null;
  /** 카테고리 기본 보관 기간으로 추정한 소비기한. 응답이 누락·비정상이면 null로 두고 확인받는다 */
  expirationDate: string | null;
  /** 등록 전 메모리 전용. 직접 고친 날짜와 직접 추가한 품목은 구매일 변경으로 덮지 않는다 */
  expirationDateOverridden?: boolean;
};

export type ScanResult = {
  /** OCR이 못 읽으면 빈 값. 등록할 때는 둘 다 필요(domain-rules 3) */
  storeName: string | null;
  storeCode: components["schemas"]["ReceiptCreateRequest"]["storeCode"] | null;
  purchasedOn: string | null;
  purchasedTime: string | null;
  receiptNumber: string | null;
  items: ScanItem[];
  /**
   * OCR이 못 읽은 칸. 이 칸만 사용자가 고칠 수 있고, OCR이 읽은 매장명·구매일은 고치지 않는다(#321, 12/03 결정).
   * 사용자가 채운 뒤에도 다시 고칠 수 있게 처음 OCR 결과로 정한다. 없으면(미리보기) 지금 값이 비었는지로 본다
   */
  ocrMissing?: { storeName: boolean; purchase: boolean };
};

/** 최신 API 20 계약. 생성 스키마에 아직 없는 #173 필드는 여기서 보완한다. */
export type ReceiptScanResponse = Omit<components["schemas"]["ScanResponse"], "items"> & {
  items: (Omit<components["schemas"]["ScanItem"], "expirationDate"> & {
    expirationDate?: string | null;
  } & Pick<ScanItem, "packageUnit" | "unitsPerPackage" | "requiresQuantityConfirmation">)[];
};

/** 선택 필드를 화면 값으로 정규화하고 포장 관측값을 유지한다. */
export function scanResponseToResult(response: ReceiptScanResponse): ScanResult {
  return {
    ...response,
    storeName: response.storeName ?? null,
    storeCode: response.storeCode ?? null,
    purchasedOn: response.purchasedOn ?? null,
    purchasedTime: response.purchasedTime ?? null,
    receiptNumber: response.receiptNumber ?? null,
    ocrMissing: { storeName: !response.storeName?.trim(), purchase: !response.purchasedOn },
    items: response.items.map((item) => ({
      ...item,
      amount: item.amount ?? null,
      expirationDate: isDateOnly(item.expirationDate) ? item.expirationDate : null,
      expirationDateOverridden: false,
      requiresQuantityConfirmation:
        item.requiresQuantityConfirmation === true || item.amount == null,
      ...(item.amount != null && { confirmedUnit: item.unit }),
    })),
  };
}

/** 등록 조건과 화면 안내에서 공유하는 수량 미확정 판정. 자동 보정하지 않는다. */
export function needsQuantityConfirmation(
  item: Pick<ScanItem, "amount" | "requiresQuantityConfirmation">,
) {
  return item.amount == null || item.amount <= 0 || item.requiresQuantityConfirmation === true;
}

/** #102에서 원본 capture.image와 함께 API 21로 보낼 최종 편집값. */
export function toReceiptPayload(result: ScanResult) {
  if (
    !result.storeName?.trim() ||
    !result.purchasedOn ||
    result.items.length === 0 ||
    result.items.some((item) => needsQuantityConfirmation(item) || !isDateOnly(item.expirationDate))
  )
    return null;
  return {
    storeName: result.storeName,
    ...(result.storeCode && { storeCode: result.storeCode }),
    purchasedOn: result.purchasedOn,
    ...(result.purchasedTime && { purchasedTime: result.purchasedTime }),
    ...(result.receiptNumber && { receiptNumber: result.receiptNumber }),
    items: result.items.map((item) => ({
      name: item.name,
      categoryCode: item.categoryCode,
      storage: item.storage,
      amount: item.amount!,
      confirmedUnit: item.unit,
      ...(item.purchaseQuantity != null && { purchaseQuantity: item.purchaseQuantity }),
      ...(item.packageUnit != null && { packageUnit: item.packageUnit }),
      ...(item.unitsPerPackage != null && { unitsPerPackage: item.unitsPerPackage }),
      ...(item.volume != null && { volume: item.volume }),
      ...(item.price != null && { price: item.price }),
      // 위에서 날짜 유효성을 확인한 품목만 등록한다.
      expirationDate: item.expirationDate!,
    })),
  };
}

export const SCAN_PATH = RECEIPT_SCAN_PATH;

export const SCAN_RESULT_PATH = RECEIPT_SCAN_RESULT_PATH;
export const SCAN_ITEM_NEW_PATH = `${SCAN_PATH}/items/new`;

/** 품목 수정(p3.3.1) 주소. OCR 품목은 id가 없어 순서로 찾는다 */
export function scanItemEditHref(index: number): string {
  return `${SCAN_PATH}/items/${index}/edit`;
}

/** 품목 가격 합(화면의 "식재료 금액"). 가격이 없는 품목은 0원 */
export function sumScanPrice(items: readonly ScanItem[]): number {
  return items.reduce((sum, item) => sum + (item.price ?? 0), 0);
}

/** OCR 품목 → 재료 입력 카드 값(냉장고 재료 수정과 같은 카드, lib/ingredient-form). id는 순서 */
export function scanItemToDetail(item: ScanItem, index: number): IngredientDetail {
  // 양을 못 읽은 품목은 0에서 시작해 사용자가 넣는다
  return { id: index, ...item, amount: item.requiresQuantityConfirmation ? 0 : (item.amount ?? 0) };
}

/** 구매일 "2026-11-21" + 시각 "14:32" → "2026. 11. 21.(토) 14:32". 시각이 없으면 날짜만 */
export function formatScanPurchase(purchasedOn: string, purchasedTime: string | null): string {
  const date = dayjs(purchasedOn).format("YYYY. M. D.(ddd)");
  return purchasedTime ? `${date} ${purchasedTime.slice(0, 5)}` : date;
}

/** 사용자가 고친 매장명 또는 구매일(p3.3 수정 시트, #321) */
export type ScanInfoEdit =
  { storeName: string } | { purchasedOn: string; purchasedTime: string | null };

/** 서버 기준 데이터가 누락된 경우만 구분해 구체적인 안내를 표시한다. */
export class ReceiptExpiryEstimationError extends Error {
  constructor() {
    super("소비기한을 다시 계산하지 못했어요. 잠시 후 다시 시도해 주세요");
    this.name = "ReceiptExpiryEstimationError";
  }
}

export const RECEIPT_INFO_UPDATING_MESSAGE =
  "영수증 정보를 반영하고 있어요. 잠시 후 다시 수정해 주세요";

/** 매장명·구매일 수정을 결과에 반영한다. 매장 코드(배지)는 OCR 값을 그대로 두고, 고칠 수 있는 칸(ocrMissing)도 그대로 둔다 */
export function applyScanInfoEdit(
  result: ScanResult,
  info: ScanInfoEdit,
  categories: readonly Pick<
    components["schemas"]["IngredientCategoryResponse"],
    "code" | "defaultShelfLifeDays"
  >[] = [],
): ScanResult {
  if (
    !("purchasedOn" in info) ||
    info.purchasedOn === result.purchasedOn ||
    !isDateOnly(info.purchasedOn)
  )
    return { ...result, ...info };
  const shelfLife = new Map(
    categories.map((category) => [category.code, category.defaultShelfLifeDays]),
  );
  return {
    ...result,
    ...info,
    items: result.items.map((item) => {
      // 직접 추가한 품목·기존 미리보기 값은 출처가 없으므로 자동 추정으로 취급하지 않는다.
      if (item.expirationDateOverridden !== false) return item;
      const days = shelfLife.get(item.categoryCode);
      if (days === undefined || !Number.isInteger(days) || days < 0)
        throw new ReceiptExpiryEstimationError();
      return {
        ...item,
        expirationDate: dayjs(info.purchasedOn).add(days, "day").format("YYYY-MM-DD"),
      };
    }),
  };
}

/** 다른 입력만 고쳤다면 추정 상태를 유지하고 직접 바꾼 소비기한은 이후 재계산에서 제외한다. */
export function applyScanItemEdit(original: ScanItem, edited: ScanItem): ScanItem {
  return {
    ...original,
    ...edited,
    expirationDateOverridden:
      original.expirationDateOverridden === true ||
      edited.expirationDateOverridden === true ||
      original.expirationDate !== edited.expirationDate,
  };
}

/** 매장명 직접 입력 최대 글자 수(#321). 서버는 빈 값만 막는다 */
export const STORE_NAME_MAX = 50;

/**
 * 구매일 입력 형식(피그마 p3.3-ocr 결과-구매일 수정): "YYMMDD-시간-분", 시간·분은 없어도 된다.
 * 숫자 키패드에 "-"가 없는 기기도 있어 "2612031430"처럼 붙여 써도 받는다
 */
const PURCHASE_INPUT = /^(\d{2})(\d{2})(\d{2})(?:-(\d{1,2})-(\d{1,2})|(\d{2})(\d{2}))?$/;
export const PURCHASE_FORMAT_MESSAGE = "YYMMDD-시간-분으로 작성해 주세요";

export type PurchaseInputResult =
  | { purchasedOn: string; purchasedTime: string | null; error?: never }
  | { error: string; purchasedOn?: never; purchasedTime?: never };

/**
 * 구매일 입력 "261203-14-30" → purchasedOn "2026-12-03", purchasedTime "14:30"(시간이 없으면 null).
 * 없는 날짜·시각, 오늘(KST) 이후, 6개월이 지난 날(RECEIPT_TOO_OLD와 같은 기준)은 오류 문구를 돌려준다.
 * 6개월 기준은 서버가 등록 때 다시 확인한다(domain-rules 3)
 */
export function parsePurchaseInput(value: string, today: string): PurchaseInputResult {
  const match = PURCHASE_INPUT.exec(value.trim());
  if (!match) return { error: PURCHASE_FORMAT_MESSAGE };
  const [, yy, mm, dd] = match;
  const hour = match[4] ?? match[6];
  const minute = match[5] ?? match[7];
  const purchasedOn = `20${yy}-${mm}-${dd}`;
  // 2월 30일처럼 없는 날짜는 다른 날로 넘어가므로 다시 써서 같은지 본다
  if (dayjs(purchasedOn).format("YYYY-MM-DD") !== purchasedOn) {
    return { error: "없는 날짜예요" };
  }
  if (purchasedOn > today) return { error: "오늘 이후 날짜는 작성할 수 없어요" };
  if (dayjs(purchasedOn).isBefore(dayjs(today).subtract(6, "month"), "day")) {
    return { error: "6개월이 지난 영수증은 등록할 수 없어요" };
  }
  if (hour === undefined || minute === undefined) return { purchasedOn, purchasedTime: null };
  const h = Number(hour);
  const m = Number(minute);
  if (h > 23 || m > 59) return { error: "없는 시각이에요" };
  return {
    purchasedOn,
    purchasedTime: `${String(h).padStart(2, "0")}:${String(m).padStart(2, "0")}`,
  };
}

/** 구매일 수정 시트의 처음 값: "2026-11-21" + "14:32" → "261121-14-32". 날짜가 없으면 빈 칸 */
export function toPurchaseInput(purchasedOn: string | null, purchasedTime: string | null): string {
  if (!purchasedOn) return "";
  const date = dayjs(purchasedOn).format("YYMMDD");
  return purchasedTime ? `${date}-${purchasedTime.slice(0, 2)}-${purchasedTime.slice(3, 5)}` : date;
}

/** 다 채운 입력 값 → OCR 품목. 필수 값이 비면 null(버튼이 꺼져 있어 보통 오지 않음) */
export function draftToScanItem(draft: IngredientDraft): ScanItem | null {
  const { name, categoryCode, storage, expirationDate, unit, unitSource, amount, price } = draft;
  if (
    !name.trim() ||
    !categoryCode ||
    !storage ||
    !isDateOnly(expirationDate) ||
    !unit ||
    amount <= 0
  )
    return null;
  return {
    name: name.trim(),
    categoryCode,
    storage,
    expirationDate,
    unit,
    ...(unitSource && { unitSource }),
    amount,
    price,
  };
}

/** 영수증 재료 수정·추가의 재료명·가격 시트 문구(피그마 p3.3.1·p3.3.2, 냉장고 시트와 다름) */
export const RECEIPT_TEXT_SHEET_COPY: TextSheetCopyByKind = {
  name: {
    title: "재료명 수정",
    placeholder: "변경할 재료명을 작성해 주세요.",
    confirmLabel: "수정",
    notes: ["제품명이 아닌 재료명을 작성해 주세요.", "비비고 냉동 만두 X → 만두 O"],
  },
  price: {
    title: "재료 가격",
    placeholder: "변경할 재료 가격을 작성해 주세요",
    confirmLabel: "수정",
    notes: ["가격을 정확히 작성할수록 소비 패턴 분석률이 올라가요"],
  },
};

/** 재료 목록 아래 안내 박스(피그마 p3.3-ocr 결과 6510:11343). 재료 수정(p2.1·p3.3.1) 안내와 같은 문구 */
export const RESULT_NOTICE =
  "무게와 소비기한은 추정값이니 확인해 주세요. 재료명과 단위가 장바구니와 다르면 자동 차감되지 않고, 냉장고 추가 후에는 단위를 수정할 수 없어요.";

/**
 * 소비기한 날짜 → 상태와 문구(D-N, D-DAY, 폐기-N). 기준은 domain-rules 2(지남·당일=위험, 1~3일=임박, 그 외=여유).
 * 냉장고(저장된 재료)는 서버가 준 status·dDay를 그대로 쓴다. 등록 전 OCR 결과는 저장 전이고 사용자가 소비기한을 고치므로
 * 이 화면에서만 계산한다(11/25 결정, blueprint §10 예외). 오늘은 서버와 같게 KST 날짜(lib/dayjs todayInKst)를 넘긴다.
 */
export function getExpiry(
  expirationDate: string | null | undefined,
  today: string,
): { status: ExpiryStatus; text: string } {
  if (!isDateOnly(expirationDate) || !isDateOnly(today))
    return { status: "DANGER", text: "소비기한 확인 필요" };
  const days = dayjs(expirationDate).diff(dayjs(today), "day");
  if (days < 0) return { status: "DANGER", text: `폐기-${-days}` };
  if (days === 0) return { status: "DANGER", text: "D-DAY" };
  return { status: days <= 3 ? "SOON" : "OK", text: `D-${days}` };
}

/** 마크업 확인용 값(피그마 p3.3-ocr 결과와 같은 품목). 미리보기(app/dev)에서만 쓴다 */
export const SAMPLE_SCAN_RESULT: ScanResult = {
  storeName: "GS 프레쉬 마트 봉천점",
  storeCode: "GS_FRESH",
  purchasedOn: "2026-11-21",
  purchasedTime: "14:32",
  receiptNumber: "0412-0087",
  items: [
    {
      name: "오겹살",
      categoryCode: "MEAT",
      storage: "FREEZER",
      amount: 600,
      unit: "G",
      price: 23400,
      expirationDate: "2026-11-26",
    },
    {
      name: "돼지 목살",
      categoryCode: "MEAT",
      storage: "FREEZER",
      // 피그마 "수량 측정 불가"
      amount: null,
      unit: "G",
      price: 11500,
      expirationDate: "2026-11-28",
    },
  ],
};

/** 품목 수정 확인용 값(피그마 p3.3.1 위 요약 줄 "목살 · 냉동실 · 500g · 2026년 12월 21일"). 미리보기(app/dev)에서만 쓴다 */
export const SAMPLE_SCAN_EDIT_ITEM: ScanItem = {
  name: "목살",
  categoryCode: "MEAT",
  storage: "FREEZER",
  amount: 500,
  unit: "G",
  unitSource: "CATALOG",
  price: 14500,
  expirationDate: "2026-12-21",
};

/**
 * 사전에 없어 기본값 개로 정한 품목(unitSource=DEFAULT, #642). 수정·추가 수량 시트에 단위 칩이 보인다.
 * 미리보기(app/dev)에서만 쓴다
 */
export const SAMPLE_SCAN_DEFAULT_UNIT_ITEM: ScanItem = {
  name: "트러플오일",
  categoryCode: "SEASONING",
  storage: "PANTRY",
  amount: 1,
  unit: "EA",
  unitSource: "DEFAULT",
  price: 32000,
  expirationDate: "2027-06-30",
};
