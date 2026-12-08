"use client";

import { useEffect, useRef } from "react";
import Image from "next/image";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { SubHeader } from "@/components/SubHeader/SubHeader";

import styles from "./FailurePage.module.css";

type FailurePageProps = {
  /** 그림 위 큰 회색 영문(피그마 "404 Error"·"Time out"·"Failed"). 꾸밈이라 읽지 않는다 */
  headline: string;
  /** 가운데 그림(꾸밈). src는 public 경로, size는 피그마 그림 크기(정사각형, 그림 자리 280 안 가운데) */
  image: { src: string; size: number };
  /** 첫 줄: 무슨 일이 있었는지. 화면 제목(h1) */
  title: string;
  /** 둘째 줄: 무엇을 하면 되는지 */
  description: string;
  /** 아래 고정 버튼 */
  action: { label: string; onClick: () => void };
  /** 헤더 ←. 기본은 router.back()(SubHeader) */
  onBack?: () => void;
};

/**
 * 화면 전체를 쓰는 실패 안내(피그마 404 6346:5700, 타임 아웃 6364:5291, p3.3-요청 실패 6324:6249).
 * ← 헤더, 가운데 영문 글자·그림·두 줄 안내, 아래 고정 큰 버튼. 화면이 바뀌며 나타나므로 안내는 role="alert"로 바로 읽힌다.
 */
export function FailurePage({
  headline,
  image,
  title,
  description,
  action,
  onBack,
}: FailurePageProps) {
  const figureRef = useRef<HTMLDivElement>(null);

  // 그림이 올라오는 애니메이션은 화면이 자리 잡은 다음 프레임에 시작한다. 처음 연 화면은 서버 HTML이 먼저 그려지고,
  // 문서 스크롤바(lib/page-scrollbar, OverlayScrollbars)가 붙으며 body 안 요소를 떼었다 다시 붙여서
  // 처음부터 CSS 애니메이션을 걸면 두 번 돈다
  useEffect(() => {
    const frame = requestAnimationFrame(() => figureRef.current?.setAttribute("data-entered", ""));
    return () => cancelAnimationFrame(frame);
  }, []);

  return (
    <div className={styles.page}>
      <SubHeader onBack={onBack} />
      <main className={styles.main}>
        <div className={styles.content}>
          <p className={styles.headline} aria-hidden="true">
            {headline}
          </p>
          <div ref={figureRef} className={styles.figure}>
            <Image
              src={image.src}
              alt=""
              width={image.size}
              height={image.size}
              className={styles.image}
              priority
            />
          </div>
          <div role="alert">
            <h1 className={styles.message}>{title}</h1>
            <p className={styles.message}>{description}</p>
          </div>
        </div>
      </main>
      <BottomBar>
        <Button onClick={action.onClick}>{action.label}</Button>
      </BottomBar>
    </div>
  );
}
