// OCR 실패 화면(피그마 p3.3-요청 실패 6543:8890)의 code별 두 줄 문구.
// 미리보기(/dev/p3, 서버 컴포넌트)도 code 목록을 읽으므로 "use client" 파일이 아닌 여기에 둔다.

import { isApiError } from "@/lib/api/errors";

export type ScanFailureCopy = { title: string; description: string };

/** 피그마 기본 문구. 모르는 code·입력 오류·서버 오류도 이 문구 */
const DEFAULT_COPY: ScanFailureCopy = {
  title: "영수증을 찍지 못했어요",
  description: "영수증을 다시 찍어 주세요",
};

/**
 * API 20(POST /api/v1/user/receipts/scan) 실패 code별 문구(errors.md 29~37번, 7·8번).
 * 첫 줄은 무슨 일인지, 둘째 줄은 할 일. 한 줄이 넘치지 않게 12자 안팎으로 쓴다
 */
const COPY_BY_CODE: Record<string, ScanFailureCopy> = {
  RECEIPT_NOT_RECOGNIZED: {
    title: "영수증을 인식하지 못했어요",
    description: "영수증을 다시 찍어 주세요",
  },
  OCR_UPSTREAM_ERROR: {
    title: "영수증을 분석하지 못했어요",
    description: "잠시 후 다시 찍어 주세요",
  },
  OCR_TIMEOUT: { title: "분석이 너무 오래 걸렸어요", description: "잠시 후 다시 찍어 주세요" },
  CLIENT_TIMEOUT: { title: "분석이 너무 오래 걸렸어요", description: "잠시 후 다시 찍어 주세요" },
  NETWORK_OFFLINE: { title: "인터넷에 연결되지 않았어요", description: "연결을 확인해 주세요" },
  RECEIPT_NO_FOOD_ITEMS: {
    title: "식재료가 없는 영수증이에요",
    description: "식재료 영수증을 찍어 주세요",
  },
  RECEIPT_TOO_OLD: { title: "6개월이 지난 영수증이에요", description: "최근 영수증을 찍어 주세요" },
  RECEIPT_DUPLICATE: {
    title: "이미 등록한 영수증이에요",
    description: "다른 영수증을 찍어 주세요",
  },
  FILE_TOO_LARGE: { title: "사진 파일이 너무 커요", description: "10MB 이하 사진을 골라 주세요" },
  UNSUPPORTED_FILE_TYPE: {
    title: "지원하지 않는 사진 형식이에요",
    description: "다른 사진을 골라 주세요",
  },
};

/** 문구가 따로 있는 code. 미리보기(/dev/p3)가 code마다 한 화면씩 보인다 */
export const SCAN_FAILURE_CODES = Object.keys(COPY_BY_CODE);

/** 분석 요청이 던진 오류의 문구. 모르는 오류는 피그마 기본 문구 */
export function getScanFailureCopy(error: unknown): ScanFailureCopy {
  return (isApiError(error) && COPY_BY_CODE[error.code]) || DEFAULT_COPY;
}
