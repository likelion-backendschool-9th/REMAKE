"use client";

import Link from "next/link";

import { todayInKst } from "@/lib/dayjs";

import { recipeResultPath } from "../../../../_lib/recipe-generation";
import { IngredientSummary } from "../../../_components/IngredientSummary/IngredientSummary";
import { formatRecentExpiryLabel, type RecentRecipeList } from "../../_lib/saved-recipes";

import styles from "./RecentRecipeSection.module.css";

type RecentRecipeSectionProps = {
  /** 최근 생성한 미저장 레시피 목록(GET /user/recipes/recent). 비어 있으면 섹션을 그리지 않는다 */
  list?: RecentRecipeList;
  /** 오늘 날짜(KST YYYY-MM-DD). 미리보기 고정용, 없으면 KST 오늘 날짜를 쓴다 */
  today?: string;
};

/**
 * 저장 버튼을 누르지 않고 나온 최근 생성 레시피(3일 임시 보관).
 * 미저장 레시피가 1건 이상 있을 때만 "저장한 레시피" 위에 노출하며, 누르면 결과 화면(p4.1.3)으로 이동해
 * 저장·요리 완료·다시 받기를 이어서 할 수 있다.
 */
export function RecentRecipeSection({ list, today }: RecentRecipeSectionProps) {
  if (!list || list.items.length === 0) return null;
  const referenceToday = today ?? todayInKst();

  return (
    <section className={styles.section} aria-labelledby="recent-recipes-title">
      <div className={styles.heading}>
        <h2 id="recent-recipes-title" className={styles.title}>
          최근 생성한 레시피
          <span className={styles.count}>{list.items.length}</span>
        </h2>
        <span className={styles.notice}>{list.retentionDays}일간 임시 보관</span>
      </div>

      <ul className={styles.rows}>
        {list.items.map((row) => (
          <li key={row.recipeId} className={styles.row}>
            <Link href={recipeResultPath(row.recipeId)} className={styles.rowLink}>
              <span className={styles.info}>
                <span className={styles.name}>{row.title}</span>
                <IngredientSummary
                  className={styles.sub}
                  summary={row.ingredientSummary}
                  extraCount={row.extraIngredientCount}
                />
              </span>
              <span className={styles.expiry}>
                {formatRecentExpiryLabel(row.expiresAt, referenceToday)}
              </span>
            </Link>
          </li>
        ))}
      </ul>
    </section>
  );
}
