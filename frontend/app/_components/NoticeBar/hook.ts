import { useEffect, useLayoutEffect, useRef, useState } from "react";

const ROTATE_MS = 10000;

/** 다음 문구가 아래에서 올라오며 나타난다(피그마 순환). 글자를 담은 요소는 그대로 두고 이 애니메이션만 다시 튼다 */
const ENTER_KEYFRAMES: Keyframe[] = [
  { opacity: 0, transform: "translateY(0.5rem)" },
  { opacity: 1, transform: "translateY(0)" },
];
const ENTER_TIMING: KeyframeAnimationOptions = { duration: 280, easing: "ease-out" };

export type NoticeBarOptions = {
  /** 가장 급한 알림 한 줄(서버가 주는 문구). messages가 없거나 1건 이하일 때 사용 */
  message: string;
  /** 안 읽은 알림 문구(최신순). 2건 이상이면 세로 페이드로 순환. 빈 문자열은 호출 측에서 걸러 둔다 */
  messages?: readonly string[];
  /** 안 읽은 알림 개수 */
  unreadCount: number;
};

/** 동작 줄이기 설정을 따라간다 */
function useReducedMotion() {
  const [reduceMotion, setReduceMotion] = useState(false);

  useEffect(() => {
    const media = window.matchMedia("(prefers-reduced-motion: reduce)");
    const sync = () => setReduceMotion(media.matches);
    sync();
    media.addEventListener("change", sync);
    return () => media.removeEventListener("change", sync);
  }, []);

  return reduceMotion;
}

/** 탭이 숨겨졌는지 따라간다 */
function useTabHidden() {
  const [tabHidden, setTabHidden] = useState(false);

  useEffect(() => {
    const syncHidden = () => setTabHidden(document.hidden);
    syncHidden();
    document.addEventListener("visibilitychange", syncHidden);
    return () => document.removeEventListener("visibilitychange", syncHidden);
  }, []);

  return tabHidden;
}

/**
 * 안 읽은 알림 문구를 10초마다 돌려 보인다. 동작 줄이기면 최신 1건만, 호버·포커스·숨긴 탭이면 멈춘다(WCAG 2.2.2).
 * 최신 문구·개수가 바뀌면 처음부터 보인다(#480).
 * 문구를 바꿀 때 글자를 담은 요소를 새로 만들지 않고 글자만 바꾼다(messageRef). 새 요소로 바꾸면 브라우저가 더 긴 새 문구를
 * 새 LCP로 다시 기록해, 아무것도 누르지 않고 보고 있으면 LCP가 10초·20초로 늘어난다(#537 후속). 같은 요소는 다시 기록하지 않는다.
 */
export function useNoticeBar({ message, messages, unreadCount }: NoticeBarOptions) {
  const lines = messages && messages.length > 0 ? messages : message ? [message] : [];
  const newest = lines[0] ?? "";
  // 같은 문구의 새 알림도 잡히게 개수까지 넣는다(요약에 id가 없음)
  const newestKey = `${newest}|${unreadCount}`;
  const [tick, setTick] = useState(0);
  const [seenNewestKey, setSeenNewestKey] = useState(newestKey);
  const [hoverOrFocus, setHoverOrFocus] = useState(false);
  const reduceMotion = useReducedMotion();
  const tabHidden = useTabHidden();

  // 최신 문구·개수가 바뀌면 처음부터 보여 준다(#480: 완료·실패 알림이 바로 보이게)
  if (seenNewestKey !== newestKey) {
    setSeenNewestKey(newestKey);
    setTick(0);
  }

  // 동작 줄이기면 순환하지 않고 최신 1건만. 호버·포커스·숨긴 탭이면 멈춤(WCAG 2.2.2)
  const rotate = lines.length > 1 && !reduceMotion;
  const paused = hoverOrFocus || tabHidden;
  const index = rotate ? tick % lines.length : 0;
  const shown = lines[index] ?? message;
  // 화면 이동으로 헤더가 다시 마운트될 때 첫 페인트에 들어오는 애니메이션이 돌면 알림 띠가 깜박인다.
  // 순환으로 tick이 올라간 뒤에만 입장을 쓴다(#390 / PR #720)
  const animateEnter = rotate && tick > 0;
  const messageRef = useRef<HTMLSpanElement>(null);

  // 순환으로 넘어갈 때만 들어오는 애니메이션을 같은 요소에 다시 튼다(동작 줄이기면 rotate가 false라 돌지 않는다).
  // 새 글자가 제자리에 한 번 그려진 뒤 애니메이션이 시작되면 깜박이므로, 그리기 전(레이아웃 효과)에 시작한다
  useLayoutEffect(() => {
    if (!animateEnter) return;
    const animation = messageRef.current?.animate(ENTER_KEYFRAMES, ENTER_TIMING);
    return () => animation?.cancel();
  }, [animateEnter, tick]);

  useEffect(() => {
    if (!rotate || paused) return;
    const id = window.setInterval(() => {
      setTick((current) => current + 1);
    }, ROTATE_MS);
    return () => window.clearInterval(id);
  }, [rotate, paused, lines.length]);

  // 순환 문구 대신 최신 문구를 이름에 넣어 스크린리더·음성 제어가 보이는 글을 읽게 한다(WCAG 2.5.3)
  const accessibleName =
    unreadCount > 0 ? `${newest}, 안 읽은 알림 ${unreadCount}개` : newest || "알림";

  const pause = () => setHoverOrFocus(true);
  const resume = () => setHoverOrFocus(false);

  return { messageRef, shown, accessibleName, pause, resume };
}
