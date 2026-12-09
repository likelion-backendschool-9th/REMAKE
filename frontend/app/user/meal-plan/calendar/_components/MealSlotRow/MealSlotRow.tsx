import Link from "next/link";

import { MenuDotsVerticalIcon, StarIcon } from "@solar-icons/react/bold";

import { IconButton } from "@/components/IconButton/IconButton";
import { Spinner } from "@/components/Spinner/Spinner";
import { TRANSITION_FORWARD } from "@/lib/nav-transition";

import { getMealLabel } from "../../../_lib/meal-plan";
import type { MealSlot } from "../../_lib/calendar";

import styles from "./MealSlotRow.module.css";

type MealSlotRowProps = {
  slot: MealSlot;
  /** ⋮ 누르기: 식단 삭제·레시피 교체 시트(지난 날이면 쓰는 쪽에서 토스트). 없으면 ⋮를 그리지 않는다 */
  onMore?: () => void;
  /** 줄을 눌러 레시피 상세로 갈 때(이벤트 meal_slot_opened) */
  onOpen?: () => void;
  /**
   * 이 칸을 지우는 중(DELETE, API 41)이거나 레시피를 바꾸는 중(REPLACE, API 42). ⋮ 자리에 같은 크기(24) 스피너를 그리고,
   * 화면 낭독기는 하는 일에 맞춰 읽는다
   */
  pendingAction?: "DELETE" | "REPLACE" | null;
  /** ⋮를 잠시 끈다. 다른 칸을 지우거나 바꾸는 중이면 끝날 때까지 하나씩만 보낸다 */
  isMoreDisabled?: boolean;
};

/**
 * 피그마 p5 식단 바텀 시트 한 줄(328×61): 끼니 칩(아침·점심·저녁 색) + 레시피 이름(★ 즐겨찾기) + 재료 요약(점으로 구분, +N) + ⋮(24, 오른쪽 끝).
 * 줄을 누르면 레시피 상세로 간다(domain-rules 5).
 */
export function MealSlotRow({
  slot,
  onMore,
  onOpen,
  pendingAction = null,
  isMoreDisabled = false,
}: MealSlotRowProps) {
  return (
    <div className={styles.row} aria-busy={pendingAction !== null || undefined}>
      <Link
        href={`/user/recipe/recipes/${slot.recipeId}`}
        className={styles.main}
        onClick={onOpen}
        transitionTypes={[...TRANSITION_FORWARD]}
      >
        <span className={styles.chip} data-meal={slot.mealType}>
          {getMealLabel(slot.mealType)}
        </span>
        <span className={styles.text}>
          <span className={styles.title}>
            {slot.title}
            {slot.favorite && <StarIcon className={styles.star} aria-label="즐겨찾기" role="img" />}
          </span>
          <span className={styles.ingredients}>
            {slot.ingredientSummary.map((name, index) => (
              <span key={`${name}-${index}`} className={styles.ingredient}>
                {name}
              </span>
            ))}
            {slot.extraIngredientCount > 0 && (
              <span className={styles.extra}>+{slot.extraIngredientCount}</span>
            )}
          </span>
        </span>
      </Link>
      {pendingAction !== null ? (
        <span className={styles.pending}>
          <Spinner label={pendingAction === "DELETE" ? "식단을 지우는 중" : "레시피를 바꾸는 중"} />
        </span>
      ) : (
        onMore && (
          <IconButton
            icon={<MenuDotsVerticalIcon />}
            iconSize={24}
            label={`${slot.title} 더 보기`}
            onClick={onMore}
            disabled={isMoreDisabled}
            className={styles.more}
          />
        )
      )}
    </div>
  );
}
