"use client";

import {
  type ComponentPropsWithoutRef,
  type CSSProperties,
  type ElementType,
  type ReactNode,
  useEffect,
  useRef,
} from "react";

import type { OverlayScrollbars } from "overlayscrollbars";

import { cx } from "@/lib/cx";
import { loadOverlayScrollbars, overlayScrollbarOptionsFor } from "@/lib/overlay-scrollbar";
import { initNestedSmoothScroll } from "@/lib/smooth-scroll";

import styles from "./overlayScroll.module.css";

type OverlayScrollProps<T extends ElementType> = {
  /** 기본 div. nav·main·form처럼 의미를 지켜야 할 때만 바꾼다 */
  as?: T;
  /** 가로로만 넘기는 영역은 x. 기본은 세로 */
  axis?: "x" | "y";
  /**
   * 휠·터치 스크롤을 문서처럼 부드럽게 한다(Lenis, lib/smooth-scroll). 세로 상자만.
   * 화면 전체를 덮는 드로워처럼 이 상자가 화면의 주 스크롤일 때 켠다. 시트 목록 같은 안쪽 상자는 기본 스크롤로 둔다
   */
  smooth?: boolean;
  className?: string;
  style?: CSSProperties;
  /** 막대 안쪽 배치(flex·여백). 호스트는 스크롤 크기만 맡는다 */
  contentClassName?: string;
  contentStyle?: CSSProperties;
  children: ReactNode;
} & Omit<ComponentPropsWithoutRef<T>, "as" | "children" | "className" | "style">;

/**
 * 화면 안 스크롤 상자에 문서와 같은 겹침 스크롤바를 붙인다.
 * 뷰포트·내용 요소는 리액트가 그리게 넘긴다. 라이브러리가 자식을 옮기면 다음 렌더에서 트리가 어긋난다.
 * 라이브러리는 하이드레이션 뒤에 받아 붙인다(loadOverlayScrollbars). 그전에는 기본 스크롤로 움직이고 기본 막대는 숨긴다.
 * 주간 카드, 요일 트랙, 휠 피커에는 쓰지 않는다.
 */
export function OverlayScroll<T extends ElementType = "div">({
  as,
  axis = "y",
  smooth = false,
  className,
  style,
  contentClassName,
  contentStyle,
  children,
  ...rest
}: OverlayScrollProps<T>) {
  const Tag = (as ?? "div") as ElementType;
  const hostRef = useRef<HTMLElement>(null);
  const viewportRef = useRef<HTMLDivElement>(null);
  const contentRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const host = hostRef.current;
    const viewport = viewportRef.current;
    const content = contentRef.current;
    if (!host || !viewport || !content) return;
    let instance: OverlayScrollbars | null = null;
    let disposed = false;
    void loadOverlayScrollbars().then((create) => {
      if (disposed || !create) return;
      instance = create(
        { target: host, elements: { viewport, content } },
        overlayScrollbarOptionsFor(axis),
      );
    });
    const destroySmooth = smooth && axis === "y" ? initNestedSmoothScroll(viewport, content) : null;
    return () => {
      disposed = true;
      destroySmooth?.();
      instance?.destroy();
    };
  }, [axis, smooth]);

  return (
    <Tag
      ref={(node: HTMLElement | null) => {
        hostRef.current = node;
      }}
      className={className}
      style={style}
      {...rest}
    >
      <div ref={viewportRef} className={cx(styles.viewport, axis === "x" ? styles.x : styles.y)}>
        <div ref={contentRef} className={contentClassName} style={contentStyle}>
          {children}
        </div>
      </div>
    </Tag>
  );
}
