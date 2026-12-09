// 페이지 푸시 전환 방향 태그(#390). Link·router.push/replace의 transitionTypes에 쓴다.

/** 깊이 증가(목록→상세, 설정→하위) */
export const NAV_FORWARD = "nav-forward";
/** 부모로 복귀(←, 완료 후 목록) */
export const NAV_BACK = "nav-back";
/** 상단 탭·리다이렉트성 replace — 짧은 페이드 */
export const NAV_TAB = "nav-tab";

export const TRANSITION_FORWARD = [NAV_FORWARD] as const;
export const TRANSITION_BACK = [NAV_BACK] as const;
export const TRANSITION_TAB = [NAV_TAB] as const;

type NavigateOptions = { transitionTypes?: string[] };
type Router = {
  push: (href: string, options?: NavigateOptions) => void;
  replace: (href: string, options?: NavigateOptions) => void;
};

export function pushForward(router: Router, href: string): void {
  router.push(href, { transitionTypes: [...TRANSITION_FORWARD] });
}

export function pushBack(router: Router, href: string): void {
  router.push(href, { transitionTypes: [...TRANSITION_BACK] });
}

export function replaceBack(router: Router, href: string): void {
  router.replace(href, { transitionTypes: [...TRANSITION_BACK] });
}

export function replaceTab(router: Router, href: string): void {
  router.replace(href, { transitionTypes: [...TRANSITION_TAB] });
}

export function pushTab(router: Router, href: string): void {
  router.push(href, { transitionTypes: [...TRANSITION_TAB] });
}
