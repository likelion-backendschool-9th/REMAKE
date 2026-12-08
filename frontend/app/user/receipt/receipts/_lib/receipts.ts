// 영수증 목록(p3)·상세(p3.2) 값. 모양은 API 22(GET /user/receipts?month=)·23 응답을 따랐다.
// 월 합계·평균 차이·주차 묶음은 서버가 계산한 값을 그대로 쓴다(화면에서 다시 계산하지 않음).

import { dayjs } from "@/lib/dayjs";
import { env } from "@/lib/env";
import { formatNumber } from "@/lib/format";
import type { CategoryCode, FridgeUnit, StorageCode } from "@/lib/ingredients";
import type { MonthlyReceiptsData, ReceiptDetailData } from "@/lib/queries/receipts";

export type ReceiptRow = {
  id: number;
  /** 매장 코드(StoreBadge). 모르면 null */
  storeCode: string | null;
  storeName: string;
  /** "2026-11-18" */
  purchasedOn: string;
  itemCount: number;
  totalAmount: number;
};

export type ReceiptWeek = {
  /** 서버 문구. 예: "11월 4주차" */
  label: string;
  startDate: string;
  endDate: string;
  totalAmount: number;
  receipts: ReceiptRow[];
};

export type ReceiptMonth = {
  /** "2026-11" */
  month: string;
  totalAmount: number;
  /** 내 평균과의 차이(원). 양수=더 씀, 음수=덜 씀, null=비교할 기록 없음(숨김, 제안) */
  averageDiffAmount: number | null;
  weeks: ReceiptWeek[];
};

/** 영수증을 볼 수 있는 달 수(구매일 6개월 보관, domain-rules 3) */
export const RECEIPT_MONTHS = 6;

/** "2026-11-18" → "11월 18일(수)" */
export function formatPurchaseDay(date: string): string {
  return dayjs(date).format("M월 D일(ddd)");
}

/** 오늘부터 지난 6개월 "2026-11", "2026-10" … (최신 먼저) */
export function recentMonths(today: string): string[] {
  return Array.from({ length: RECEIPT_MONTHS }, (_, i) =>
    dayjs(today).startOf("month").subtract(i, "month").format("YYYY-MM"),
  );
}

/**
 * 평균 차이 문구 조각. 화면은 "내 평균보다 {amount} {더|덜} 썼어요"로 그리고 금액만 강조한다.
 * 0이면 null("내 평균과 같게 썼어요", 피그마 없음, 제안)
 */
export function averageDiffParts(diff: number): { amount: string; isOver: boolean } | null {
  if (diff === 0) return null;
  return { amount: `${formatNumber(Math.abs(diff))}원`, isOver: diff > 0 };
}

/** 월 버튼 이름. "2026-11" → "26년 11월 영수증"(피그마 p3-영수증) */
export function formatReceiptMonthLabel(month: string): string {
  return `${dayjs(`${month}-01`).format("YY년 M월")} 영수증`;
}

/** 영수증 상세(API 23) */
export type ReceiptDetail = {
  id: number;
  storeCode: string | null;
  storeName: string;
  /** "2026-11-21". 구매 시각은 보이지 않는다(API 23에 없음, 11/25 결정으로 피그마의 시각 표시를 뺌) */
  purchasedOn: string;
  /** 영수증 원본 이미지 주소. 없으면 원본 칸을 그리지 않는다 */
  imageUrl: string | null;
  items: ReceiptItem[];
  totalAmount: number;
};

export type ReceiptItem = {
  name: string;
  categoryCode: CategoryCode;
  /** 재료 그림(이름이 같은 사전 재료 그림, 없으면 카테고리 그림). 카테고리 그림이면 화면이 지금 카테고리 WebP로 그린다 */
  imageUrl: string | null;
  storage: StorageCode;
  amount: number;
  unit: FridgeUnit;
  /** 품목 가격(원). 서버가 모르면 null이고 금액을 그리지 않는다 */
  price: number | null;
};

/** API 22 응답 → 화면 값. 평균 차이가 없으면(비교할 기록 없음) null로 통일한다 */
export function toReceiptMonth(data: MonthlyReceiptsData): ReceiptMonth {
  return { ...data, averageDiffAmount: data.averageDiffAmount ?? null };
}

/**
 * API 23 응답 → 화면 값. 원본 사진 주소는 로그인 쿠키가 필요한 API 주소("/api/v1/user/receipts/{id}/image")라서
 * API 서버 주소를 붙여 브라우저가 쿠키와 함께 직접 받게 한다(운영은 같은 도메인이라 주소가 비어 있다).
 * 품목 그림은 서버 imageUrl을 그대로 쓴다(냉장고·장바구니와 같게).
 */
export function toReceiptDetail(data: ReceiptDetailData): ReceiptDetail {
  return {
    ...data,
    imageUrl: data.imageUrl ? `${env.apiBaseUrl}${data.imageUrl}` : null,
    items: data.items.map((item) => ({
      ...item,
      imageUrl: item.imageUrl ?? null,
      price: item.price ?? null,
    })),
  };
}

/** 오늘이 속한 달("2026-11")을 0으로 본 달 차이. 이번 달 0, 지난달 -1 … (이벤트 month_offset) */
export function monthOffset(month: string, today: string): number {
  return dayjs(`${month}-01`).diff(dayjs(today).startOf("month"), "month");
}

/** "2026-11-21" → "2026. 11. 21.(토)" */
export function formatPurchaseDate(date: string): string {
  return dayjs(date).format("YYYY. M. D.(ddd)");
}

/** 마크업 확인용 값(피그마 p3-영수증과 같음 + 지난주 묶음 하나). 미리보기(app/dev)에서만 쓴다 */
export const SAMPLE_RECEIPT_MONTH: ReceiptMonth = {
  month: "2026-11",
  totalAmount: 214500,
  averageDiffAmount: 25000,
  weeks: [
    {
      label: "11월 4주차",
      startDate: "2026-11-16",
      endDate: "2026-11-22",
      totalAmount: 149500,
      receipts: [
        {
          id: 31,
          storeCode: "CU",
          storeName: "CU 편의점 연신내점",
          purchasedOn: "2026-11-18",
          itemCount: 12,
          totalAmount: 98500,
        },
        {
          id: 30,
          storeCode: "GS25",
          storeName: "GS25 편의점 연신내점",
          purchasedOn: "2026-11-16",
          itemCount: 4,
          totalAmount: 52000,
        },
      ],
    },
    {
      label: "11월 3주차",
      startDate: "2026-11-09",
      endDate: "2026-11-15",
      totalAmount: 65000,
      receipts: [
        {
          id: 29,
          storeCode: "EMART",
          storeName: "이마트 은평점",
          purchasedOn: "2026-11-15",
          itemCount: 7,
          totalAmount: 65000,
        },
      ],
    },
  ],
};

/** 마크업 확인용 값(피그마 p3.2-영수증 디테일과 같음). 미리보기(app/dev)에서만 쓴다 */
export const SAMPLE_RECEIPT_DETAIL: ReceiptDetail = {
  id: 28,
  storeCode: "GS_FRESH",
  storeName: "GS 프레쉬 마트 봉천점",
  purchasedOn: "2026-11-21",
  imageUrl: "/images/receipt/sample-receipt.webp",
  totalAmount: 95800,
  items: [
    {
      name: "목살",
      categoryCode: "MEAT",
      imageUrl: null,
      storage: "FREEZER",
      amount: 600,
      unit: "G",
      price: 19500,
    },
    {
      name: "오렌지 주스",
      categoryCode: "BEVERAGE",
      imageUrl: null,
      storage: "FRIDGE",
      amount: 1.5,
      unit: "L",
      price: 7500,
    },
    {
      name: "달걀",
      categoryCode: "DAIRY_EGG",
      imageUrl: "/images/ingredients/egg.webp",
      storage: "FRIDGE",
      amount: 30,
      unit: "EA",
      price: 6500,
    },
    {
      name: "키조개 관자",
      categoryCode: "SEAFOOD",
      imageUrl: null,
      storage: "FREEZER",
      amount: 1,
      unit: "KG",
      price: 30500,
    },
    {
      name: "칵테일 새우",
      categoryCode: "SEAFOOD",
      imageUrl: null,
      storage: "FREEZER",
      amount: 1,
      unit: "KG",
      price: 20500,
    },
    {
      name: "배추",
      categoryCode: "VEGETABLE",
      imageUrl: "/images/ingredients/napa_cabbage.webp",
      storage: "FREEZER",
      amount: 1,
      unit: "KG",
      price: 7800,
    },
    {
      name: "당근",
      categoryCode: "VEGETABLE",
      imageUrl: "/images/ingredients/carrot.webp",
      storage: "FREEZER",
      amount: 1,
      unit: "KG",
      price: 3500,
    },
  ],
};
