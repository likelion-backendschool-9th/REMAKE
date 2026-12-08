// /user 공통 FlashToastHost가 띄우는 짧은 토스트.
// 화면 이동 직전(router.push 전)뿐 아니라, 같은 화면에서 식단표 생성 결과가 왔을 때에도 쓴다.
// 여러 건이 겹치면 큐에 넣어 한 건이 끝난 뒤 다음을 띄운다(화면 안 토스트와 자리가 겹치지 않게 FlashToastHost는 한 단 위에 둔다).

type FlashToast = {
  message: string;
  variant: "default" | "success" | "error";
  id: number;
  destination?: string;
};

const queue: FlashToast[] = [];
let lastId = 0;
const listeners = new Set<() => void>();

function notify() {
  for (const listener of listeners) listener();
}

/**
 * FlashToastHost에 토스트를 한 번 띄운다.
 * 예: showFlashToast("식단을 완성하면 알림을 보내 드려요")
 * destination이 있으면 그 pathname에 도착했을 때만 꺼낸다.
 */
export function showFlashToast(
  message: string,
  variant: FlashToast["variant"] = "default",
  destination?: string,
) {
  lastId += 1;
  queue.push({ message, variant, id: lastId, destination });
  notify();
}

/**
 * 지금 pathname에 맞는 다음 토스트를 꺼낸다(FlashToastHost만 부른다).
 * destination이 다른 건 건너뛰지 않고 큐 앞에 남겨 둔다.
 */
export function takeFlashToast(pathname?: string): FlashToast | null {
  const index = queue.findIndex((item) => !item.destination || item.destination === pathname);
  if (index < 0) return null;
  const [next] = queue.splice(index, 1);
  return next ?? null;
}

/** 큐에 대기 중인 토스트가 있는지(Host가 보이는 중이면 다음을 이어 받기 위해 구독) */
export function hasFlashToast(): boolean {
  return queue.length > 0;
}

export function subscribeFlashToast(listener: () => void) {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}
