import styles from "./IngredientSummary.module.css";

/**
 * 목록의 재료 요약. 서버가 앞 3개 이름을 " · "로 이어 주고 나머지 개수는 따로 준다
 * (API 33·49·50). 칸이 좁으면 이름만 자르고, 줄은 "+N"으로 끝난다. 말줄임(...)은 쓰지 않는다.
 */
export function IngredientSummary({
  summary,
  extraCount,
  className,
}: {
  summary: string;
  extraCount: number;
  className?: string;
}) {
  return (
    <span className={className ? `${styles.root} ${className}` : styles.root}>
      <span className={styles.names}>{summary}</span>
      {extraCount > 0 && <span className={styles.extra}>+{extraCount}</span>}
    </span>
  );
}
