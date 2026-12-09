import styles from "./MealPlanQuotaNotice.module.css";

/**
 * "이번 달에 남은 식단표 생성 N회"(N회는 text/warning). 식단표 빈 화면·추가 시트·생성 화면 버튼 위(domain-rules 5).
 * remaining이 없으면(API 27 응답 전) 숫자를 비워 둔다. 0회가 잠깐 보였다가 바뀌지 않게 한다(PR #705 리뷰)
 */
export function MealPlanQuotaNotice({ remaining }: { remaining: number | undefined }) {
  return (
    <>
      이번 달에 남은 식단표 생성{" "}
      {remaining !== undefined && <span className={styles.count}>{remaining}회</span>}
    </>
  );
}
