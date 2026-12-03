import { useId } from "react";
import Image from "next/image";

import { Checkbox } from "@/components/Checkbox/Checkbox";
import { SmallButton } from "@/components/SmallButton/SmallButton";
import { TextButton } from "@/components/TextButton/TextButton";
import { formatUnitAmount, getCategoryImage } from "@/lib/ingredients";

import type { CartGroup } from "../../_lib/cart";

import styles from "./CartItemRow.module.css";

type CartItemRowProps = {
  group: CartGroup;
  isChecked: boolean;
  disabled?: boolean;
  /** 삭제 모드면 체크가 빨강 */
  isDeleteMode: boolean;
  /** 레시피별 줄을 펼쳤는지 */
  isExpanded: boolean;
  onToggle: () => void;
  onToggleExpand: () => void;
  /** 레시피별 줄의 [레시피 삭제]. 지울 장바구니 항목 id */
  onDeleteRecipe: (id: number) => void;
};

/**
 * 피그마 p7 장바구니 리스트 한 줄: 체크박스 + 그림 44×29 + 재료·합계 수량(Remake/content) + [레시피 확인].
 * 체크박스·그림·글을 눌러도 선택이 바뀐다(라벨).
 * 같은 재료(이름·단위)는 레시피가 달라도 한 줄로 묶어 합계를 보인다(#499). 레시피 이름은 기본 줄에 없고,
 * [레시피 확인]으로 펼치면(레시피가 하나여도) 레시피별 줄(이름·수량·[레시피 삭제])이 보이고 버튼이 [리스트 닫기]가 된다(#513).
 * [레시피 삭제]는 그 레시피의 장바구니 줄 하나만 지운다. 합계는 남은 줄의 합이라 그만큼 줄고, 마지막 줄을 지우면 재료 줄도 사라진다.
 */
export function CartItemRow({
  group,
  isChecked,
  disabled = false,
  isDeleteMode,
  isExpanded,
  onToggle,
  onToggleExpand,
  onDeleteRecipe,
}: CartItemRowProps) {
  const inputId = useId();
  const listId = useId();

  return (
    <div className={styles.item}>
      <div className={styles.row}>
        <label htmlFor={inputId} className={styles.select}>
          <Checkbox
            id={inputId}
            checked={isChecked}
            disabled={disabled}
            onChange={onToggle}
            tone={isDeleteMode ? "danger" : "primary"}
          />
          <span className={styles.body}>
            <Image
              src={getCategoryImage(group.categoryCode)}
              alt=""
              width={44}
              height={29}
              className={styles.image}
            />
            <span className={styles.name}>
              {group.name} {formatUnitAmount(group.amount, group.unit)}
            </span>
          </span>
        </label>
        <SmallButton
          className={styles.recipeToggle}
          onClick={onToggleExpand}
          aria-expanded={isExpanded}
          aria-controls={listId}
          aria-label={`${group.name} ${isExpanded ? "레시피 리스트 닫기" : "레시피 확인"}`}
        >
          {isExpanded ? "리스트 닫기" : "레시피 확인"}
        </SmallButton>
      </div>
      {isExpanded && (
        <ul id={listId} className={styles.recipes}>
          {group.items.map((item) => (
            <li key={item.id} className={styles.recipeRow}>
              <span className={styles.recipeText}>
                <span className={styles.recipeTitle}>{item.recipeTitle}</span>
                <span className={styles.recipeAmount}>
                  {formatUnitAmount(item.amount, item.unit)}
                </span>
              </span>
              <TextButton
                tone="danger"
                className={styles.deleteRecipe}
                onClick={() => onDeleteRecipe(item.id)}
                disabled={disabled}
                aria-label={`${item.recipeTitle}의 ${item.name} 장바구니에서 삭제`}
              >
                레시피 삭제
              </TextButton>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
