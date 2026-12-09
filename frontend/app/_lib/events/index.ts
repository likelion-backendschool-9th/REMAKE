// 이벤트 트래킹 공개 진입점(blueprint §11). 화면은 여기서 track·trackErrorShown만 가져다 쓴다.
// screen_viewed·app_opened는 공통 훅(app/_providers/event-tracking, app/_hooks/useScreen)이 보낸다.

export { createApiTransport, isEventsAuthenticated, setEventsAuthenticated } from "./api-transport";
export { CLIENT_EVENT_KEYS, type ClientEventName, type ClientEventProperties } from "./catalog";
export {
  type ClientPlatform,
  getClientHeaders,
  getCurrentScreen,
  pushScreenOverlay,
} from "./context";
export { createMockTransport } from "./mock-transport";
export { SCREEN_CODES, type ScreenCode, screenFromPathname } from "./screens";
export {
  type ClientEvent,
  type EventTransport,
  flushEvents,
  type FlushReason,
  MAX_BATCH_SIZE,
  type SendResult,
  setEventTransport,
  startEventTracking,
  track,
  trackErrorShown,
  trackScreenView,
} from "./tracker";
