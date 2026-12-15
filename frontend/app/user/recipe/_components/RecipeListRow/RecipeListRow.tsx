"use client";

import { type ReactNode, useState } from "react";
import Link from "next/link";

import { StarIcon } from "@solar-icons/react/bold";

import { IconButton } from "@/components/IconButton/IconButton";
import { TRANSITION_FORWARD } from "@/lib/nav-transition";

import { IngredientSummary } from "../IngredientSummary/IngredientSummary";

import styles from "./recipeListRow.module.css";

type RecipeListRowProps = {
  href: string;
  title: string;
  /** 저장하지 않은 레시피(만든 뒤 3일 동안 남음, #681)면 이름 옆 빨간 "저장되지 않은 레시피" 태그 */
  isUnsaved?: boolean;
  /** 오른쪽 별(FavoriteStar) */
  star: ReactNode;
} & (
  | { ingredientSummary: string; extraIngredientCount: number; caption?: never }
  /** 재료 대신 보일 둘째 줄(공유한 글의 공유 날짜). 한 줄로 말줄임한다 */
  | { caption: string; ingredientSummary?: never; extraIngredientCount?: never }
);

/**
 * 레시피 목록 한 줄(피그마 p4.1 6535-7513, p1.3.6-설정-나의 레시피 6570-6568): 이름(+ 저장되지 않은 레시피 태그)과
 * 재료 요약, 오른쪽 즐겨찾기 별. 레시피 홈 저장 목록과 나의 레시피 전체·즐겨찾기 탭이 같이 쓴다.
 */
export function RecipeListRow({
  href,
  title,
  isUnsaved = false,
  star,
  ingredientSummary,
  extraIngredientCount,
  caption,
}: RecipeListRowProps) {
  return (
    <li className={styles.row}>
      <Link href={href} className={styles.rowLink} transitionTypes={[...TRANSITION_FORWARD]}>
        <span className={styles.nameLine}>
          <span className={styles.name}>{title}</span>
          {isUnsaved && <span className={styles.unsavedTag}>저장되지 않은 레시피</span>}
        </span>
        {caption !== undefined ? (
          <span className={`${styles.sub} ${styles.subClamp}`}>{caption}</span>
        ) : (
          <IngredientSummary
            className={styles.sub}
            summary={ingredientSummary}
            extraCount={extraIngredientCount}
          />
        )}
      </Link>
      {star}
    </li>
  );
}

/**
 * 즐겨찾기 별(API 36·37). 켜짐 노랑, 꺼짐 회색.
 * 켜질 때(꺼짐 → 켜짐) 살짝 커졌다 줄어들며 뒤로 노란 고리가 퍼진다. live는 서버 응답으로 노랗게 바뀌는 순간에 맞춘다.
 * 처음 그릴 때와 끌 때는 움직이지 않는다
 */
export function FavoriteStar({
  title,
  isFavorite,
  disabled,
  onToggle,
}: {
  title: string;
  isFavorite: boolean;
  disabled?: boolean;
  onToggle: () => void;
}) {
  const [popCount, setPopCount] = useState(0);
  const [wasFavorite, setWasFavorite] = useState(isFavorite);
  // 켜짐으로 바뀐 렌더에서 바로 세어 key를 바꾼다(애니메이션을 처음부터 다시 튼다)
  if (isFavorite !== wasFavorite) {
    setWasFavorite(isFavorite);
    if (isFavorite) setPopCount((count) => count + 1);
  }

  return (
    <IconButton
      icon={
        <span key={popCount} className={styles.starIcon} data-pop={popCount > 0 || undefined}>
          <StarIcon />
        </span>
      }
      label={`${title} 즐겨찾기`}
      aria-pressed={isFavorite}
      disabled={disabled}
      onClick={onToggle}
      className={styles.star}
    />
  );
}
