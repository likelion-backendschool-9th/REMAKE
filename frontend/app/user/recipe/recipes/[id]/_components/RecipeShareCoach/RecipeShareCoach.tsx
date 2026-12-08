"use client";

import { type RefObject, useLayoutEffect, useRef } from "react";

import { MenuDotsVerticalIcon } from "@solar-icons/react/bold";

import styles from "./RecipeShareCoach.module.css";

/** BottomSheet와 같은 포털에서 실제 DOM 메뉴·시트 위치를 측정해 안내를 겹친다. */
export function RecipeShareCoach({
  menuRef,
  descriptionId,
  onDisplayed,
}: {
  menuRef: RefObject<HTMLSpanElement | null>;
  descriptionId: string;
  onDisplayed: () => void;
}) {
  const rootRef = useRef<HTMLDivElement>(null);
  const shareCalloutRef = useRef<HTMLDivElement>(null);
  const displayedRef = useRef(onDisplayed);
  useLayoutEffect(() => {
    displayedRef.current = onDisplayed;
  });

  useLayoutEffect(() => {
    const root = rootRef.current;
    const menu = menuRef.current;
    const layer = root?.closest<HTMLElement>("[data-bottom-sheet-layer]");
    const sheet = layer?.querySelector<HTMLElement>('[role="dialog"]');
    if (!root || !menu || !layer || !sheet) return;
    let frame = 0;
    let paintFrame = 0;
    let reported = false;
    const update = () => {
      const bounds = layer.getBoundingClientRect();
      const target = menu.getBoundingClientRect();
      const bottom = sheet.getBoundingClientRect();
      if (!target.width || !bottom.height || document.visibilityState !== "visible") return;
      root.style.setProperty("--menu-left", `${target.left - bounds.left}px`);
      root.style.setProperty("--menu-top", `${target.top - bounds.top}px`);
      root.style.setProperty("--menu-size", `${target.width}px`);
      root.style.setProperty("--menu-bottom", `${target.bottom - bounds.top}px`);
      root.style.setProperty("--sheet-top", `${bottom.top - bounds.top}px`);
      // 줄바꿈·글자 확대 후에도 선은 설명 아래에서 시작한다.
      const callout = shareCalloutRef.current?.getBoundingClientRect();
      if (callout) {
        const lineTop = callout.bottom - bounds.top + 12;
        root.style.setProperty("--share-line-top", `${lineTop}px`);
        root.style.setProperty(
          "--share-line-height",
          `${Math.max(0, bottom.top - bounds.top - lineTop - 8)}px`,
        );
      }
      root.dataset.ready = "";
      if (!reported) {
        cancelAnimationFrame(frame);
        cancelAnimationFrame(paintFrame);
        frame = requestAnimationFrame(() => {
          paintFrame = requestAnimationFrame(() => {
            if (document.visibilityState !== "visible" || !root.isConnected) return;
            reported = true;
            displayedRef.current();
          });
        });
      }
    };
    const observer = new ResizeObserver(update);
    [layer, menu, sheet, shareCalloutRef.current]
      .filter((element): element is HTMLElement => element !== null)
      .forEach((element) => observer.observe(element));
    window.addEventListener("resize", update);
    window.addEventListener("scroll", update, true);
    window.visualViewport?.addEventListener("resize", update);
    window.visualViewport?.addEventListener("scroll", update);
    document.addEventListener("visibilitychange", update);
    let alive = true;
    void document.fonts.ready.then(() => {
      if (alive) update();
    });
    update();
    return () => {
      alive = false;
      cancelAnimationFrame(frame);
      cancelAnimationFrame(paintFrame);
      observer.disconnect();
      window.removeEventListener("resize", update);
      window.removeEventListener("scroll", update, true);
      window.visualViewport?.removeEventListener("resize", update);
      window.visualViewport?.removeEventListener("scroll", update);
      document.removeEventListener("visibilitychange", update);
    };
  }, [menuRef]);

  return (
    <div ref={rootRef} className={styles.overlay}>
      <div className={styles.menuHighlight} aria-hidden="true">
        <MenuDotsVerticalIcon size={16} />
      </div>
      <div id={descriptionId}>
        <div className={`${styles.callout} ${styles.menuCallout}`}>
          <span className={styles.label}>메뉴 열기</span>
          <p>
            더보기 버튼을 눌러
            <br />
            메뉴를 열 수 있어요
          </p>
        </div>
        <div ref={shareCalloutRef} className={`${styles.callout} ${styles.shareCallout}`}>
          <span className={styles.label}>공유하기</span>
          <p>
            요리 사진과 함께
            <br />
            레시피를 공유할 수 있어요
          </p>
        </div>
      </div>
      <svg className={styles.menuLine} viewBox="0 0 42 39" aria-hidden="true">
        <path d="M6 33H30Q36 33 36 27V6" />
        <circle cx="36" cy="6" r="3.5" />
      </svg>
      <div className={styles.shareLine} aria-hidden="true" />
    </div>
  );
}
