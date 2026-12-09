"use client";

import { type CSSProperties, useEffect, useId, useLayoutEffect, useRef, useState } from "react";
import dynamic from "next/dynamic";
import Link from "next/link";
import { usePathname } from "next/navigation";

import { BoltIcon } from "@solar-icons/react/linear";
import {
  CalendarIcon,
  ChefHatIcon,
  CloseIcon,
  CodeScanIcon,
  ScannerIcon,
} from "@solar-icons/react/outline";

import { useLiquidGlass } from "@/components/LiquidGlass/useLiquidGlass";
import { showFlashToast } from "@/lib/flash-toast";
import { reloadOnImportError } from "@/lib/lazy-import";
import type { GlassEffect } from "@/lib/liquid-glass";
import { MAIN_TABS } from "@/lib/navigation";
import { useUsageQuotasQuery } from "@/lib/queries/usage-quotas";

import {
  customRecipeEntryPath,
  RECIPE_QUOTA_EXHAUSTED_SNACKBAR,
} from "../../_lib/recipe-generation";

import styles from "./QuickActionFab.module.css";

// "레시피"를 눌렀을 때만 쓰는 확인 모달·생성 흐름이라 탭 화면 첫 로딩에 싣지 않는다(#537)
const loadQuickRecipeFlow = () =>
  import("../QuickRecipeFlow/QuickRecipeFlow").then((mod) => mod.QuickRecipeFlow);
// 배포로 옛 조각 주소가 사라져 받지 못하면 한 번 새로고침해 새 버전을 받는다(lib/lazy-import)
const QuickRecipeFlow = dynamic(reloadOnImportError(loadQuickRecipeFlow), { ssr: false });

type QuickAction = {
  /** 버튼 글자(피그마) */
  label: string;
  /** 화면 읽기 프로그램이 글자 뒤에 이어 읽을 말(보이는 글자가 이름 앞에 그대로 남는다) */
  srSuffix: string;
  Icon: typeof ChefHatIcon;
} & (
  | { href: string }
  /** 화면을 옮기지 않고 지금 화면에서 빠른 레시피 생성(확인 모달 → API 28)을 시작한다 */
  | { action: "quick-recipe" }
);

/**
 * 1차 테스트 후기(핵심 기능으로 바로 못 감)로 넣은 바로 가기 4개. 주소는 blueprint §4 화면 표.
 * 레시피는 화면을 옮기지 않고 레시피 홈의 빠른 레시피 생성과 같은 확인 모달을 바로 연다(QuickRecipeFlow).
 * 닫기 버튼에 가까운 것부터 둔다(화면에는 위에서부터 영수증·식단표·커스텀·레시피, 피그마 6425:7749).
 */
const QUICK_ACTIONS: readonly QuickAction[] = [
  { label: "레시피", srSuffix: " 만들기", action: "quick-recipe", Icon: ChefHatIcon },
  { label: "커스텀", srSuffix: " 레시피", href: "/user/recipe/custom", Icon: CodeScanIcon },
  {
    label: "식단표",
    srSuffix: " 만들기",
    href: "/user/meal-plan/meal-plans/new",
    Icon: CalendarIcon,
  },
  { label: "영수증", srSuffix: " 촬영", href: "/user/receipt/scan", Icon: ScannerIcon },
];

/** 피그마 플로팅 버튼(6425:7870 등)의 GLASS: 굴절 0.8, 깊이 10, 빛 -45° 0.8, 분산 0.5, 흐림 0 */
const FAB_GLASS: GlassEffect = {
  refraction: 0.8,
  depth: 10,
  dispersion: 0.5,
  lightAngle: -45,
  lightIntensity: 0.8,
  frost: 0,
};

/** 버튼을 띄우는 화면: 메인 헤더가 있는 상단 탭 5개(냉장고·영수증·레시피·식단표·장바구니) */
const VISIBLE_PATHS: ReadonlySet<string> = new Set(MAIN_TABS.map((tab) => tab.href));

type QuickActionFabProps = {
  /** 미리보기(/dev)용. 주소와 상관없이 보인다 */
  preview?: boolean;
  /** 미리보기용. 처음부터 펼쳐 둔다 */
  initialOpen?: boolean;
};

/**
 * 피그마 플로팅 버튼(액션 전 6425:7622 / 액션 후 6425:7749). /user 레이아웃에 하나 두고 상단 탭 화면에서만 보인다.
 * 레이아웃은 화면을 옮겨도 남아 있으므로, 보일 때마다 안쪽을 새로 그려 크기 측정·글라스 필터를 다시 건다.
 */
export function QuickActionFab({ preview = false, initialOpen = false }: QuickActionFabProps) {
  const pathname = usePathname();
  if (!preview && !VISIBLE_PATHS.has(pathname)) return null;
  return <QuickActionMenu pathname={pathname} initialOpen={initialOpen} preview={preview} />;
}

/**
 * 오른쪽 아래 "빠른 사용"을 누르면 "닫기"로 바뀌고, 바로 가기 4개가 가까운 것부터 차례로 아래에서 위로 스르륵 떠오른다
 * (닫을 때는 먼 것부터 내려가며 사라진다). 버튼은 모두 리퀴드 글라스(피그마 GLASS: 굴절·분산·빛 -45°)로 그린다.
 * 바로 가기를 누르거나, 바깥을 누르거나, Esc를 누르거나, 다른 화면으로 가면 닫힌다.
 * 하단 고정 영역이 있는 화면(장바구니·식단표)에서는 그 위에 뜨고, 시트·모달이 열리면 숨는다(CSS).
 */
function QuickActionMenu({
  pathname,
  initialOpen,
  preview,
}: {
  pathname: string;
  initialOpen: boolean;
  preview: boolean;
}) {
  // 펼친 화면 주소. 다른 화면으로 가면 주소가 달라져 저절로 닫힌다
  const [openedAt, setOpenedAt] = useState<string | null>(initialOpen ? pathname : null);
  const isOpen = openedAt === pathname;
  // 닫힌 메뉴 4개의 유리 굴절 지도는 버튼에 손을 댔을 때(올리기·누르기·초점) 만든다. 누르기보다 먼저 와서 펼칠 때는 준비돼 있다.
  // 처음부터 만들면 숨겨 둔 4개 때문에 탭 화면 첫 로딩이 늦어졌다(#537)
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
  const listId = useId();
  // 훅이 돌려준 값은 낱개로 받는다(ref가 든 묶음을 렌더 중에 읽으면 React 컴파일러 규칙에 걸린다)
  const {
    ref: toggleRef,
    element: toggleButton,
    style: toggleGlassStyle,
    layers: toggleLayers,
  } = useLiquidGlass<HTMLButtonElement>(FAB_GLASS);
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

  return (
    <nav ref={rootRef} className={styles.root} aria-label="빠른 사용">
      <button
        ref={toggleRef}
        type="button"
        className={`${styles.glass} ${styles.toggle}`}
        style={{ ...toggleGlassStyle, ...toggleWidthStyle }}
        aria-expanded={isOpen}
        aria-controls={listId}
        data-open={isOpen || undefined}
        onClick={() => {
          armGlass();
          setOpenedAt(isOpen ? null : pathname);
        }}
        onPointerEnter={armGlass}
        onPointerDown={armGlass}
        onFocus={armGlass}
      >
        {toggleLayers}
        {/* 두 글자 묶음을 겹쳐 두고 바꿔 보인다. 안 보이는 쪽은 버튼 이름에서 뺀다 */}
        <span
          ref={closedRef}
          className={styles.face}
          data-face="closed"
          aria-hidden={isOpen || undefined}
        >
          <BoltIcon className={styles.icon} aria-hidden="true" />
          빠른 사용
        </span>
        <span
          ref={openRef}
          className={styles.face}
          data-face="open"
          aria-hidden={!isOpen || undefined}
        >
          <CloseIcon className={styles.icon} aria-hidden="true" />
          <span className={styles.srOnly}>빠른 사용 </span>닫기
        </span>
      </button>

      {/* 닫혀 있으면 inert로 초점·누르기를 막고, 사라지는 애니메이션이 끝난 뒤 숨긴다(CSS visibility) */}
      <ul id={listId} className={styles.list} data-open={isOpen || undefined} inert={!isOpen}>
        {QUICK_ACTIONS.map((action, order) => (
          <li
            key={action.label}
            className={styles.item}
            style={{ "--order": order, "--count": QUICK_ACTIONS.length } as CSSProperties}
          >
            <QuickActionItem
              action={
                "href" in action && action.href === "/user/recipe/custom"
                  ? { ...action, href: customRecipeEntryPath(pathname) }
                  : action
              }
              isGlassEnabled={isGlassArmed}
              onSelect={() => {
                setOpenedAt(null);
                if (!("action" in action)) return;
                // 모달이 닫히면 초점이 돌아올 곳. 누른 버튼은 목록이 닫히며 inert가 된다
                toggleButton?.focus();
                if (isRecipeQuotaExhausted) {
                  showFlashToast(RECIPE_QUOTA_EXHAUSTED_SNACKBAR);
                  return;
                }
                setQuickRecipeAt(pathname);
              }}
            />
          </li>
        ))}
      </ul>

      {quickRecipeAt === pathname && (
        <QuickRecipeFlow live={!preview} onClose={() => setQuickRecipeAt(null)} />
      )}
    </nav>
  );
}

function QuickActionItem({
  action,
  isGlassEnabled,
  onSelect,
}: {
  action: QuickAction;
  /** false면 굴절 지도를 아직 만들지 않는다(닫힌 동안 숨겨 둔 항목) */
  isGlassEnabled: boolean;
  onSelect: () => void;
}) {
  const { ref, style, layers } = useLiquidGlass<HTMLElement>(FAB_GLASS, {
    enabled: isGlassEnabled,
  });
  const { Icon } = action;
  const content = (
    <>
      {layers}
      <Icon className={styles.icon} aria-hidden="true" />
      {action.label}
      <span className={styles.srOnly}>{action.srSuffix}</span>
    </>
  );
  const className = `${styles.glass} ${styles.action}`;

  if ("action" in action) {
    return (
      <button
        ref={ref}
        type="button"
        className={className}
        style={style}
        aria-haspopup="dialog"
        onClick={onSelect}
      >
        {content}
      </button>
    );
  }
  return (
    <Link
      ref={ref}
      href={action.href}
      className={className}
      style={style}
      onClick={onSelect}
      transitionTypes={["nav-forward"]}
    >
      {content}
    </Link>
  );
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
