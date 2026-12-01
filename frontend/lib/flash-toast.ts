// 다음 화면에 한 번 띄우는 토스트. 화면을 옮기면서 결과를 알릴 때 쓴다
// (예: 식단표 생성 접수 → 냉장고로 가서 "식단을 완성하면 알림을 보내드려요", domain-rules 5).
// 옮겨 간 화면이 따로 받지 않아도 /user 공통 레이아웃의 FlashToastHost가 띄운다. 클라이언트 이동(router.push) 전에 부른다.

type FlashToast = {
  message: string;
  variant: "default" | "success" | "error";
  id: number;
  destination?: string;
};

let pending: FlashToast | null = null;
let lastId = 0;
const listeners = new Set<() => void>();

/** 다음에 그려지는 /user 화면에 토스트를 한 번 띄운다. 예: showFlashToast("식단을 완성하면 알림을 보내드려요") */
export function showFlashToast(
  message: string,
  variant: FlashToast["variant"] = "default",
  destination?: string,
) {
  lastId += 1;
  pending = { message, variant, id: lastId, destination };
  for (const listener of listeners) listener();
}

/** 띄울 토스트를 꺼내고 비운다(FlashToastHost만 부른다) */
export function takeFlashToast(pathname?: string): FlashToast | null {
  if (pending?.destination && pending.destination !== pathname) return null;
  const next = pending;
  pending = null;
  return next;
}

export function subscribeFlashToast(listener: () => void) {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}
