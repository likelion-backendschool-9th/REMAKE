"use client";

import { type CSSProperties, useId } from "react";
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
import { reloadOnImportError } from "@/lib/lazy-import";
import type { GlassEffect } from "@/lib/liquid-glass";
import { MAIN_TABS } from "@/lib/navigation";

import { customRecipeEntryPath } from "../../_lib/recipe-generation";
import { loadQuickRecipeFlow, useQuickActionMenu } from "./hook";

import styles from "./quickActionFab.module.css";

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
  const listId = useId();
  // 훅이 돌려준 값은 낱개로 받는다(ref가 든 묶음을 렌더 중에 읽으면 React 컴파일러 규칙에 걸린다)
  const {
    ref: toggleRef,
    element: toggleButton,
    style: toggleGlassStyle,
    layers: toggleLayers,
  } = useLiquidGlass<HTMLButtonElement>(FAB_GLASS);
  const {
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
    isQuickRecipeOpen,
    closeQuickRecipe,
  } = useQuickActionMenu({ pathname, initialOpen, preview, toggleButton });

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
        onClick={toggle}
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
              isArmed={isGlassArmed}
              onSelect={"action" in action ? startQuickRecipe : closeMenu}
            />
          </li>
        ))}
      </ul>

      {isQuickRecipeOpen && <QuickRecipeFlow live={!preview} onClose={closeQuickRecipe} />}
    </nav>
  );
}

function QuickActionItem({
  action,
  isArmed,
  onSelect,
}: {
  action: QuickAction;
  /**
   * false면 굴절 지도와 아이콘을 아직 그리지 않는다(닫힌 동안 숨겨 둔 항목). 아이콘 자리는 같은 크기 빈 칸으로 둔다.
   * 외곽선 아이콘 4개의 SVG가 탭 화면 HTML의 약 40%(gzip)였다
   */
  isArmed: boolean;
  onSelect: () => void;
}) {
  const { ref, style, layers } = useLiquidGlass<HTMLElement>(FAB_GLASS, {
    enabled: isArmed,
  });
  const { Icon } = action;
  const content = (
    <>
      {layers}
      {isArmed ? (
        <Icon className={styles.icon} aria-hidden="true" />
      ) : (
        <span className={styles.icon} aria-hidden="true" />
      )}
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
