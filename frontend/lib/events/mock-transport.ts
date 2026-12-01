// 가짜 전송 어댑터. 백엔드 없이 MSW로 개발할 때(NEXT_PUBLIC_API_MOCKING=true) 보낼 이벤트를 콘솔로 보여 준다.
// 실패 처리 확인: 브라우저 콘솔에서 localStorage.setItem("remake.events.mockFail", "1") 하면 매번 실패(던짐)하고,
// 이벤트는 큐에 남은 채 화면은 그대로 동작해야 한다. 되돌리기: localStorage.removeItem("remake.events.mockFail")

import { isEventsAuthenticated, setEventsAuthenticated } from "./api-transport";
import type { EventTransport } from "./tracker";

const FAIL_KEY = "remake.events.mockFail";

function shouldFail(): boolean {
  try {
    return localStorage.getItem(FAIL_KEY) === "1";
  } catch {
    return false;
  }
}

export function createMockTransport(): EventTransport {
  return {
    isAuthenticated: isEventsAuthenticated,
    send: async (events, { keepalive }) => {
      if (shouldFail()) throw new Error("[events] 가짜 전송 실패(remake.events.mockFail)");
      setEventsAuthenticated(true);
      // eslint-disable-next-line no-console -- 개발 서버 전용 가짜 어댑터라 보낼 이벤트를 콘솔(Verbose)로 보여 준다
      console.debug(
        `[events] ${events.length}개 보냄(가짜${keepalive ? ", keepalive" : ""})`,
        events,
      );
      return "sent";
    },
  };
}
