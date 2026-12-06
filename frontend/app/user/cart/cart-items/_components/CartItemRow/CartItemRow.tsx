import { useId } from "react";
import Image from "next/image";

import { Checkbox } from "@/components/Checkbox/Checkbox";
import { SmallButton } from "@/components/SmallButton/SmallButton";
import { TextButton } from "@/components/TextButton/TextButton";
import { cx } from "@/lib/cx";
import { formatUnitAmount, getIngredientImage } from "@/lib/ingredients";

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
  /** 레시피별 줄의 [냉장고 추가]. 냉장고로 옮길 장바구니 항목 id */
  onMoveRecipe: (id: number) => void;
};

/**
 * 피그마 p7 장바구니 리스트 한 줄: 체크박스 + 그림 50×50 칸 + 재료 이름(Remake/content) + [레시피 확인].
 * 체크박스·그림·글을 눌러도 선택이 바뀐다(라벨).
 * 같은 재료(이름·단위)는 레시피가 달라도 한 줄로 묶는다(#499). 기본 줄에는 이름만 있고 수량은 없다(#559).
 * [레시피 확인]으로 펼치면(레시피가 하나여도) 회색 띠에 "총 합계"와 레시피별 줄(이름·수량·[냉장고 추가])이 보이고
 * 버튼이 빨간 [리스트 닫기]가 된다(피그마 p7-장바구니-레시피 리스트 펼치기 6293-4911).
 * [냉장고 추가]는 그 레시피의 장바구니 줄 하나만 냉장고로 옮긴다. 합계는 남은 줄의 합이라 그만큼 줄고,
 * 마지막 줄을 옮기면 재료 줄도 사라진다.
 */
export function CartItemRow({
  group,
  isChecked,
  disabled = false,
  isDeleteMode,
  isExpanded,
  onToggle,
  onToggleExpand,
  onMoveRecipe,
}: CartItemRowProps) {
  const inputId = useId();
  const listId = useId();
  const imageSrc = getIngredientImage(group.categoryCode, group.imageUrl);
  const isCategoryImage = imageSrc.startsWith("/images/categories/");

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
            <span className={styles.imageFrame}>
              <Image
                src={imageSrc}
                alt=""
                width={50}
                height={isCategoryImage ? 33 : 50}
                className={cx(styles.image, isCategoryImage && styles.imageContain)}
              />
            </span>
            <span className={styles.name}>{group.name}</span>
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
        <div id={listId} className={styles.recipes}>
          <p className={styles.total}>총 {formatUnitAmount(group.amount, group.unit)}</p>
          <ul className={styles.recipeList}>
            {group.items.map((item) => (
              <li key={item.id} className={styles.recipeRow}>
                <span className={styles.recipeText}>
                  <span className={styles.recipeTitle}>{item.recipeTitle}</span>
                  <span className={styles.recipeAmount}>
                    {formatUnitAmount(item.amount, item.unit)}
                  </span>
                </span>
                <TextButton
                  className={styles.moveRecipe}
                  onClick={() => onMoveRecipe(item.id)}
                  disabled={disabled}
                  aria-label={`${item.recipeTitle}의 ${item.name} 냉장고에 추가`}
                >
                  냉장고 추가
                </TextButton>
              </li>
            ))}
          </ul>
        </div>
      )}
    </div>
  );
}
