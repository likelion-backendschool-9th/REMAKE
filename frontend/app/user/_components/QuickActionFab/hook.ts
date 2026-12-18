import { type CSSProperties, useEffect, useLayoutEffect, useRef, useState } from "react";

import { useUsageQuotasQuery } from "@/hooks/usage-quotas";
import { showFlashToast } from "@/lib/flash-toast";

import { RECIPE_QUOTA_EXHAUSTED_SNACKBAR } from "../../_lib/recipe-generation";

// 주소는 그대로인데 화면 전체가 다른 상태로 바뀔 때(예: 레시피 홈의 생성 중·실패 화면) 빠른 사용 버튼을 숨긴다.
// html에 data-quick-actions-hidden을 달고, 숨겨 달라는 곳이 모두 사라지면 뗀다(quickActionFab.module.css).
const HIDDEN_ATTR = "data-quick-actions-hidden";
let hideCount = 0;

/** active인 동안 빠른 사용 버튼을 숨긴다 */
export function useHideQuickActionFab(active = true) {
  useEffect(() => {
    if (!active) return;
    hideCount += 1;
    document.documentElement.setAttribute(HIDDEN_ATTR, "");
    return () => {
      hideCount -= 1;
      if (hideCount === 0) document.documentElement.removeAttribute(HIDDEN_ATTR);
    };
  }, [active]);
}

// "레시피"를 눌렀을 때만 쓰는 확인 모달·생성 흐름이라 탭 화면 첫 로딩에 싣지 않는다(#537)
export const loadQuickRecipeFlow = () =>
  import("../QuickRecipeFlow/QuickRecipeFlow").then((mod) => mod.QuickRecipeFlow);

export type QuickActionMenuOptions = {
  /** 지금 화면 주소. 펼친 화면·빠른 레시피 생성을 시작한 화면을 이 주소로 기억한다 */
  pathname: string;
  /** 미리보기용. 처음부터 펼쳐 둔다 */
  initialOpen: boolean;
  /** 미리보기(/dev). 남은 횟수를 받지 않는다 */
  preview: boolean;
  /** 토글 버튼 요소. Esc로 닫거나 빠른 레시피 모달을 열 때 초점을 돌려 둘 곳 */
  toggleButton: HTMLButtonElement | null;
};

/** 빠른 사용 메뉴의 펼침·닫힘, 글라스 준비, 빠른 레시피 생성 시작과 바깥 누르기·Esc 닫기 */
export function useQuickActionMenu({
  pathname,
  initialOpen,
  preview,
  toggleButton,
}: QuickActionMenuOptions) {
  // 펼친 화면 주소. 다른 화면으로 가면 주소가 달라져 저절로 닫힌다
  const [openedAt, setOpenedAt] = useState<string | null>(initialOpen ? pathname : null);
  const isOpen = openedAt === pathname;
  // 닫힌 메뉴 4개의 유리 굴절 지도와 아이콘은 버튼에 손을 댔을 때(올리기·누르기·초점) 만든다. 누르기보다 먼저 와서 펼칠 때는 준비돼 있다.
  // 처음부터 만들면 숨겨 둔 4개 때문에 탭 화면 첫 로딩이 늦어졌고(#537), 아이콘 SVG가 탭 화면 HTML을 키웠다
  const [isGlassArmed, setIsGlassArmed] = useState(initialOpen);
  const armGlass = () => {
    setIsGlassArmed(true);
    // "레시피" 확인 모달 코드도 이때 미리 받아, 느린 망에서 누른 뒤 반응이 늦는 틈을 줄인다.
    // 미리 받기 실패는 무시한다(누를 때 다시 받고, 그때도 실패하면 reloadOnImportError가 새로고침)
    loadQuickRecipeFlow().catch(() => {});
  };
  // 빠른 레시피 생성을 시작한 화면 주소. 다른 화면으로 가면(성공해 결과 화면으로 가도) 내려가며 요청을 취소한다
  const [quickRecipeAt, setQuickRecipeAt] = useState<string | null>(null);
  // 오늘 남은 레시피 생성 횟수(API 27). 펼칠 때 받아 두고, 0이면 "레시피"가 모달 대신 토스트를 띄운다(레시피 홈과 같은 문구).
  // 받기 전에 누르면 모달을 연다(서버가 429로 막으면 횟수 소진 화면)
  const quota = useUsageQuotasQuery({ enabled: !preview && isOpen });
  const isRecipeQuotaExhausted = quota.data?.recipe.remaining === 0;

  const rootRef = useRef<HTMLElement>(null);
  const { closedRef, openRef, style: toggleWidthStyle } = useToggleWidth(isOpen);

  // 펼친 동안: 바깥을 누르면 닫고, Esc는 닫은 뒤 초점을 버튼으로 돌린다
  useEffect(() => {
    if (!isOpen) return;
    const onPointerDown = (event: PointerEvent) => {
      if (!rootRef.current?.contains(event.target as Node)) setOpenedAt(null);
    };
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key !== "Escape") return;
      setOpenedAt(null);
      toggleButton?.focus();
    };
    document.addEventListener("pointerdown", onPointerDown);
    document.addEventListener("keydown", onKeyDown);
    return () => {
      document.removeEventListener("pointerdown", onPointerDown);
      document.removeEventListener("keydown", onKeyDown);
    };
  }, [isOpen, toggleButton]);

  const toggle = () => {
    armGlass();
    setOpenedAt(isOpen ? null : pathname);
  };

  const closeMenu = () => setOpenedAt(null);

  const startQuickRecipe = () => {
    setOpenedAt(null);
    // 모달이 닫히면 초점이 돌아올 곳. 누른 버튼은 목록이 닫히며 inert가 된다
    toggleButton?.focus();
    if (isRecipeQuotaExhausted) {
      showFlashToast(RECIPE_QUOTA_EXHAUSTED_SNACKBAR);
      return;
    }
    setQuickRecipeAt(pathname);
  };

  return {
    rootRef,
    closedRef,
    openRef,
    toggleWidthStyle,
    isOpen,
    isGlassArmed,
    armGlass,
    toggle,
    closeMenu,
    startQuickRecipe,
    isQuickRecipeOpen: quickRecipeAt === pathname,
    closeQuickRecipe: () => setQuickRecipeAt(null),
  };
}

/**
 * "빠른 사용" ↔ "닫기" 폭을 부드럽게 바꾸려고 두 글자 묶음의 폭을 재 CSS 변수(--face-width)로 건다.
 * auto 폭끼리는 애니메이션되지 않는다. 재기 전에는 CSS 기본값(피그마 "빠른 사용" 폭)을 쓴다.
 */
function useToggleWidth(isOpen: boolean) {
  // 콜백 ref로 두 글자 묶음 요소를 받는다(요소가 붙은 뒤 효과가 다시 돈다)
  const [closedFace, closedRef] = useState<HTMLSpanElement | null>(null);
  const [openFace, openRef] = useState<HTMLSpanElement | null>(null);
  const [widths, setWidths] = useState<{ closed: number; open: number } | null>(null);

  useLayoutEffect(() => {
    if (!closedFace || !openFace) return;
    // 글꼴을 받은 뒤 글자 폭이 바뀌면 다시 잰다(처음 관찰할 때도 한 번 불린다)
    const observer = new ResizeObserver(() =>
      setWidths((prev) => {
        const next = { closed: closedFace.offsetWidth, open: openFace.offsetWidth };
        return prev && prev.closed === next.closed && prev.open === next.open ? prev : next;
      }),
    );
    observer.observe(closedFace);
    observer.observe(openFace);
    return () => observer.disconnect();
  }, [closedFace, openFace]);

  const style = widths
    ? ({ "--face-width": `${isOpen ? widths.open : widths.closed}px` } as CSSProperties)
    : undefined;

  return { closedRef, openRef, style };
}
