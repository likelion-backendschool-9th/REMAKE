// 영수증 조회·등록·삭제에서 공유할 서버 캐시 키(API 21~24).
export const receiptKeys = {
  all: ["receipts"] as const,
  lists: () => ["receipts", "list"] as const,
  detail: (id: number) => ["receipts", "detail", id] as const,
};
