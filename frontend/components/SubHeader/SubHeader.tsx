"use client";

import type { ReactNode } from "react";
import { useRouter } from "next/navigation";

import { ArrowLeftIcon } from "@solar-icons/react/linear";

import { IconButton } from "@/components/IconButton/IconButton";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { cx } from "@/lib/cx";
import { TRANSITION_BACK } from "@/lib/nav-transition";

import styles from "./SubHeader.module.css";

type SubHeaderProps = {
  /** 화면 제목. 화면의 h1이 된다. 없으면 제목 칸을 비운다. */
  title?: string;
  /**
   * 뒤로 가기 동작. 기본은 router.back()(transitionTypes 불가 → 슬라이드 없음).
   * 부모 주소를 알면 backHref를 쓰는 편이 슬라이드가 된다(#390).
   */
  onBack?: () => void;
  /**
   * 부모 화면 주소. 있으면 ←가 Link(nav-back)로 간다.
   * onBack과 같이 있으면 onBack이 이긴다(완료 후 특수 처리 등).
   */
  backHref?: string;
  /**
   * 오른쪽 영역(피그마 오른쪽=없음/아이콘/글자).
   * 아이콘: <IconButton icon={<MenuDotsVerticalIcon />} iconSize={16} label="더보기" /> (bold 스타일, 크기는 IconButton 참고)
   * 글자: <TextButton tone="danger">삭제</TextButton>
   */
  right?: ReactNode;
  /** 제목 요소. 화면 위에 겹쳐 뜨는 드로워 안에서는 "h2"(화면의 h1은 하나만) */
  titleAs?: "h1" | "h2";
  /** 제목 id. 드로워의 aria-labelledby에 쓴다 */
  titleId?: string;
  /** 제목을 불러오는 중이면 제목 자리에 스켈레톤(피그마 p4.1.1-레시피 상세-스켈레톤) */
  isTitleLoading?: boolean;
  className?: string;
};

/** 피그마 디자인 시스템 > 1. 앱 틀 > 서브 헤더. ← + 제목 + 오른쪽. */
export function SubHeader({
  title,
  onBack,
  backHref,
  right,
  titleAs: Title = "h1",
  titleId,
  isTitleLoading = false,
  className,
}: SubHeaderProps) {
  const router = useRouter();

  const backButton =
    onBack != null ? (
      <IconButton
        icon={<ArrowLeftIcon strokeWidth={2} />}
        iconSize={22}
        align="start"
        label="뒤로 가기"
        onClick={onBack}
      />
    ) : backHref != null ? (
      <IconButton
        icon={<ArrowLeftIcon strokeWidth={2} />}
        iconSize={22}
        align="start"
        label="뒤로 가기"
        href={backHref}
        transitionTypes={[...TRANSITION_BACK]}
      />
    ) : (
      <IconButton
        icon={<ArrowLeftIcon strokeWidth={2} />}
        iconSize={22}
        align="start"
        label="뒤로 가기"
        onClick={() => router.back()}
      />
    );

  return (
    <header className={cx(styles.header, className)}>
      {backButton}
      {/* 제목이 없으면(화면 본문에 h1이 있는 경우) 빈 제목 요소를 만들지 않고 자리만 채운다 */}
      {title ? (
        <Title id={titleId} className={styles.title}>
          {title}
        </Title>
      ) : isTitleLoading ? (
        <span className={styles.title} aria-busy="true">
          <Skeleton width="8.375rem" height="1rem" />
        </span>
      ) : (
        <span className={styles.title} />
      )}
      {right && <div className={styles.right}>{right}</div>}
    </header>
  );
}
